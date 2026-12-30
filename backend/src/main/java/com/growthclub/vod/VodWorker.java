package com.growthclub.vod;

import com.aliyun.oss.OSSException;
import com.fasterxml.jackson.databind.JsonNode;
import com.growthclub.common.*;
import com.growthclub.media.*;
import jakarta.annotation.PreDestroy;
import org.slf4j.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class VodWorker {
  private static final Logger log=LoggerFactory.getLogger(VodWorker.class);
  private static final long PART_BYTES=8*1024*1024;
  private final JdbcTemplate jdbc;
  private final VodProperties props;
  private final VodEnvironment environment;
  private final VodService service;
  private final MeetingGateway meeting;
  private final VodCloud cloud;
  private final MediaDownload download;
  private final StorageLocations locations;
  private final MediaUploads uploads;
  private final MediaProbe probe;
  private final DatabaseMutex mutex;
  private final TransactionTemplate tx;
  private final AtomicBoolean busy=new AtomicBoolean();
  private long nextCleanup;
  private final ExecutorService executor=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("vod-import").factory());
  public VodWorker(JdbcTemplate jdbc,VodProperties props,VodEnvironment environment,VodService service,MeetingGateway meeting,VodCloud cloud,
      MediaDownload download,StorageLocations locations,MediaUploads uploads,MediaProbe probe,DatabaseMutex mutex,PlatformTransactionManager manager){
    this.jdbc=jdbc;this.props=props;this.environment=environment;this.service=service;this.meeting=meeting;this.cloud=cloud;
    this.download=download;this.locations=locations;this.uploads=uploads;this.probe=probe;this.mutex=mutex;tx=new TransactionTemplate(manager);
  }
  @PreDestroy public void close(){executor.shutdownNow();}
  @Scheduled(fixedDelay=1000)
  public void tick(){
    if(!props.enabled()||!props.workerEnabled()||!busy.compareAndSet(false,true))return;
    executor.execute(()->{try{runOnce();}finally{busy.set(false);}});
  }
  public void runOnce(){
    try(var lock=mutex.acquire("vod-worker",0)){
      environment.configured();if(System.currentTimeMillis()>=nextCleanup){try(var cleanupLock=mutex.acquire("media-staging-cleanup",0)){cleanup();}nextCleanup=System.currentTimeMillis()+30000;}
      Map<String,Object> job=tx.execute(status->{
        uploads.lockControl();environment.check();
        var rows=jdbc.queryForList("SELECT id FROM gcw_video_imports WHERE environment=? AND (state IN ('QUEUED','DOWNLOADING','UPLOADING','TRANSCODING') OR (state IN ('READY','FAILED') AND transcript_state='PENDING')) AND next_attempt_at<=NOW(3) AND (lease_until IS NULL OR lease_until<NOW(3)) ORDER BY next_attempt_at,created_at LIMIT 1 FOR UPDATE",props.environment());
        if(rows.isEmpty())return null;String id=Maps.text(rows.getFirst().get("id")),token=UUID.randomUUID().toString();
        jdbc.update("UPDATE gcw_video_imports SET lease_token=?,lease_until=TIMESTAMPADD(SECOND,90,NOW(3)),version=version+1 WHERE id=?",token,id);
        return service.job(id);
      });
      if(job==null)return;
      try{process(job,lock);}
      catch(Stopped ignored){}
      catch(Exception error){failed(job,error);}
      finally{jdbc.update("UPDATE gcw_video_imports SET lease_token=NULL,lease_until=NULL WHERE id=? AND lease_token=?",job.get("id"),job.get("lease_token"));}
    }catch(ApiException ignored){/* Disabled, restored, or another process owns the worker. */}
    catch(Exception error){log.warn("vod_worker_unavailable errorType={}",error.getClass().getSimpleName());}
  }
  private static class Stopped extends RuntimeException {}
  private Runnable heartbeat(Map<String,Object> job,DatabaseMutex.Lock lock){
    long[] last={0};return ()->{
      if(Thread.currentThread().isInterrupted())throw new Stopped();
      if(System.nanoTime()-last[0]<TimeUnit.SECONDS.toNanos(1))return;
      environment.check();lock.check();uploads.checkSpace(Maps.text(job.get("storage_location_id")),0);
      int count=jdbc.update("UPDATE gcw_video_imports SET lease_until=TIMESTAMPADD(SECOND,90,NOW(3)) WHERE id=? AND lease_token=? AND state=?",job.get("id"),job.get("lease_token"),job.get("state"));
      if(count!=1)throw new Stopped();last[0]=System.nanoTime();
    };
  }
  private void change(Map<String,Object> job,String state,int delay){
    environment.check();
    int updated=jdbc.update("UPDATE gcw_video_imports SET state=?,resume_state=?,version=version+1,retry_count=0,error_code=NULL,error_message=NULL,next_attempt_at=TIMESTAMPADD(SECOND,?,NOW(3)),updated_at=NOW(3) WHERE id=? AND lease_token=? AND state=?",
        state,state,delay,job.get("id"),job.get("lease_token"),job.get("state"));
    if(updated!=1)throw new Stopped();
  }
  private Path source(Map<String,Object> job){return locations.local(Maps.text(job.get("storage_location_id"))).resolve("staging/vod/"+props.environment()+"/"+job.get("id")+".mp4");}
  private void process(Map<String,Object> job,DatabaseMutex.Lock lock)throws Exception{
    var heartbeat=heartbeat(job,lock);heartbeat.run();
    switch(Maps.text(job.get("state"))){
      case "QUEUED"->{
        if("LOCAL_UPLOAD".equals(job.get("source_type")))throw VodErrors.conflict("本地上传阶段异常，请重新上传视频。");
        change(job,"DOWNLOADING",0);
      }
      case "DOWNLOADING"->download(job,heartbeat);
      case "UPLOADING"->upload(job,heartbeat);
      case "TRANSCODING"->poll(job,heartbeat);
      case "READY","FAILED"->{
        if("LOCAL_UPLOAD".equals(job.get("source_type"))){jdbc.update("UPDATE gcw_video_imports SET transcript_state='ABSENT',transcript_error=NULL WHERE id=? AND lease_token=?",job.get("id"),job.get("lease_token"));return;}
        try{
          var file=meeting.files(Maps.text(job.get("meeting_record_id"))).stream().filter(f->f.id().equals(job.get("record_file_id"))).findFirst().orElseThrow(VodErrors::missing);
          saveTranscript(job,file,heartbeat);
        }catch(Stopped e){throw e;}
        catch(Exception error){transcriptFailed(job);}
      }
      default->throw new Stopped();
    }
  }
  private void download(Map<String,Object> job,Runnable heartbeat)throws Exception{
    if("LOCAL_UPLOAD".equals(job.get("source_type")))throw VodErrors.conflict("本地视频不能通过腾讯会议下载，请重新上传。");
    var file=meeting.files(Maps.text(job.get("meeting_record_id"))).stream().filter(f->f.id().equals(job.get("record_file_id"))).findFirst().orElseThrow(VodErrors::missing);
    Path path=source(job);long[] last={0};
    download.download(file.url(),path,((Number)job.get("expected_bytes")).longValue(),Maps.text(job.get("source_validator")),bytes->{
      heartbeat.run();if(System.nanoTime()-last[0]>=TimeUnit.SECONDS.toNanos(1)){
        jdbc.update("UPDATE gcw_video_imports SET downloaded_bytes=?,updated_at=NOW(3) WHERE id=? AND lease_token=?",bytes,job.get("id"),job.get("lease_token"));last[0]=System.nanoTime();
      }
    });
    var info=probe.inspect(path,heartbeat);MessageDigest digest=MessageDigest.getInstance("SHA-256");
    try(var input=Files.newInputStream(path)){byte[] buffer=new byte[65536];int n;while((n=input.read(buffer))!=-1){digest.update(buffer,0,n);heartbeat.run();}}
    jdbc.update("UPDATE gcw_video_imports SET sha256=?,downloaded_bytes=expected_bytes WHERE id=? AND lease_token=?",HexFormat.of().formatHex(digest.digest()),job.get("id"),job.get("lease_token"));
    saveTranscript(job,file,heartbeat);
    jdbc.update("UPDATE gcw_vod_assets SET duration_seconds=?,width=?,height=? WHERE id=? AND environment=?",info.duration(),info.width(),info.height(),job.get("asset_id"),props.environment());
    change(job,"UPLOADING",0);
  }
  private void saveTranscript(Map<String,Object> job,MeetingGateway.RecordingFile file,Runnable heartbeat){
    if(file.transcriptUrl().isBlank()){jdbc.update("UPDATE gcw_video_imports SET transcript_state='ABSENT' WHERE id=? AND lease_token=?",job.get("id"),job.get("lease_token"));return;}
    try{
      byte[] bytes=download.text(file.transcriptUrl(),10*1024*1024);
      String text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString();
      if(text.length()>500000||text.indexOf('\0')>=0)throw VodErrors.invalid("TXT 内容超过限制或编码不是 UTF-8。");
      heartbeat.run();var disk=locations.local(Maps.text(job.get("storage_location_id")));disk.checkVolume(true);
      Path dest=disk.resolve("internal/vod/"+props.environment()+"/"+job.get("asset_id")+".txt");Files.createDirectories(dest.getParent());
      Path temporary=disk.resolve("internal/vod/"+props.environment()+"/"+job.get("asset_id")+".writing");
      Files.writeString(temporary,text,StandardCharsets.UTF_8);heartbeat.run();Files.move(temporary,dest,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
      jdbc.update("UPDATE gcw_video_imports SET transcript_state='READY',transcript_bytes=?,transcript_error=NULL WHERE id=? AND lease_token=?",bytes.length,job.get("id"),job.get("lease_token"));
    }catch(Stopped e){throw e;}
    catch(Exception error){transcriptFailed(job);}
  }
  private void transcriptFailed(Map<String,Object> job){
    jdbc.update("UPDATE gcw_video_imports SET transcript_state='FAILED',transcript_error='TXT 获取失败，可在任务中重试资料。' WHERE id=? AND lease_token=?",job.get("id"),job.get("lease_token"));
  }
  private void upload(Map<String,Object> job,Runnable heartbeat)throws Exception{
    String id=Maps.text(job.get("video_id"));var info=cloud.info(id,Maps.text(job.get("reference_id")));
    VodCloud.Ticket ticket;
    if(!info.isMissingNode()&&!info.isEmpty()){
      service.verifyCloud(job,info);id=info.path("VideoId").asText();
      jdbc.update("UPDATE gcw_vod_assets SET video_id=? WHERE id=? AND environment=?",id,job.get("asset_id"),props.environment());
      if(Set.of("UploadSucc","Transcoding","Normal").contains(info.path("Status").asText())){transcoding(job);return;}
      ticket=cloud.refresh(id);
    }else{
      if(!Maps.text(job.get("video_id")).isBlank())throw VodErrors.conflict("云端资源已被删除，请取消此任务后重新导入。");
      if(!props.categoryId().equals(job.get("category_id"))||!props.templateGroupId().equals(job.get("template_group_id")))throw VodErrors.conflict("导入任务的分类或模板配置已变化，请恢复原配置后重试。");
      ticket=cloud.create(Maps.text(job.get("reference_id")),Maps.text(job.get("name")),((Number)job.get("expected_bytes")).longValue());
      heartbeat.run();jdbc.update("UPDATE gcw_vod_assets SET video_id=? WHERE id=? AND environment=?",ticket.videoId,job.get("asset_id"),props.environment());
    }
    heartbeat.run();Path path=source(job);long size=((Number)job.get("expected_bytes")).longValue();
    if(!Files.isRegularFile(path)||Files.size(path)!=size)throw VodErrors.conflict("中转原文件缺失或大小异常，请检查存储后重试。");
    MessageDigest digest=MessageDigest.getInstance("SHA-256");
    try(var input=Files.newInputStream(path)){byte[] buffer=new byte[65536];int n;while((n=input.read(buffer))!=-1){digest.update(buffer,0,n);heartbeat.run();}}
    if(!HexFormat.of().formatHex(digest.digest()).equals(job.get("sha256")))throw VodErrors.conflict("中转原文件校验失败，请取消后重新导入。");
    String uploadId=Maps.text(job.get("upload_id"));List<VodCloud.Part> parts;
    if(uploadId.isBlank()){
      uploadId=cloud.begin(ticket);jdbc.update("UPDATE gcw_video_imports SET upload_id=? WHERE id=? AND lease_token=?",uploadId,job.get("id"),job.get("lease_token"));parts=new ArrayList<>();
    }else{
      try{parts=new ArrayList<>(cloud.parts(ticket,uploadId));}
      catch(OSSException e){
        if(!"NoSuchUpload".equals(e.getErrorCode()))throw e;
        var current=cloud.info(ticket.videoId,null);service.verifyCloud(job,current);
        if(Set.of("UploadSucc","Transcoding","Normal").contains(current.path("Status").asText())){transcoding(job);return;}
        uploadId=cloud.begin(ticket);jdbc.update("UPDATE gcw_video_imports SET upload_id=? WHERE id=? AND lease_token=?",uploadId,job.get("id"),job.get("lease_token"));parts=new ArrayList<>();
      }
    }
    for(int number=1; (number-1)*PART_BYTES<size;number++){
      heartbeat.run();long offset=(number-1)*PART_BYTES,length=Math.min(PART_BYTES,size-offset);int partNumber=number;
      var found=parts.stream().filter(p->p.number()==partNumber&&p.size()==length).findFirst();
      if(found.isEmpty()){
        var part=cloud.upload(ticket,uploadId,number,path,offset,length);parts.removeIf(p->p.number()==partNumber);parts.add(part);
        jdbc.update("INSERT INTO gcw_vod_parts(import_id,part_number,etag,size_bytes) VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE etag=VALUES(etag),size_bytes=VALUES(size_bytes)",job.get("id"),number,part.etag(),length);
      }
      jdbc.update("UPDATE gcw_video_imports SET uploaded_bytes=?,updated_at=NOW(3) WHERE id=? AND lease_token=?",Math.min(offset+length,size),job.get("id"),job.get("lease_token"));
    }
    heartbeat.run();parts.sort(Comparator.comparingInt(VodCloud.Part::number));cloud.complete(ticket,uploadId,parts);transcoding(job);
  }
  private void transcoding(Map<String,Object> job){
    jdbc.update("UPDATE gcw_video_imports SET processing_started_at=COALESCE(processing_started_at,NOW(3)) WHERE id=? AND lease_token=?",job.get("id"),job.get("lease_token"));change(job,"TRANSCODING",15);
    jdbc.update("UPDATE gcw_video_imports SET next_attempt_at=NOW(3) WHERE id=? AND lease_token=? AND transcode_completed_at IS NOT NULL",job.get("id"),job.get("lease_token"));
  }
  private void poll(Map<String,Object> job,Runnable heartbeat)throws Exception{
    var info=cloud.info(Maps.text(job.get("video_id")),null);service.verifyCloud(job,info);
    String status=info.path("Status").asText();
    if(Set.of("UploadFail","Blocked").contains(status))throw VodErrors.conflict("VOD 上传失败或资源已被屏蔽，请检查云端资源后重试。");
    if("Normal".equals(status)){
      var variants=cloud.playback(Maps.text(job.get("video_id")));
      var mp4=variants.stream().filter(v->v.format().equals("mp4")).findFirst();var hls=variants.stream().filter(v->v.format().equals("m3u8")).findFirst();
      if(mp4.isPresent()&&hls.isPresent()){
        download.probe(mp4.get().url());heartbeat.run();download.probe(hls.get().url());heartbeat.run();
        tx.executeWithoutResult(txStatus->{
          uploads.lockControl();environment.check();
          if(jdbc.update("UPDATE gcw_video_imports SET state='READY',ready_at=NOW(3),version=version+1,retry_count=0,error_code=NULL,error_message=NULL,updated_at=NOW(3) WHERE id=? AND lease_token=? AND state='TRANSCODING'",job.get("id"),job.get("lease_token"))!=1)throw new Stopped();
          if(jdbc.update("UPDATE gcw_vod_assets SET state='READY',unavailable_reason=NULL,cloud_checked_at=NOW(3),next_check_at=TIMESTAMPADD(SECOND,300,NOW(3)),check_version=check_version+1,updated_at=NOW(3) WHERE id=? AND environment=? AND state='IMPORTING'",job.get("asset_id"),props.environment())!=1)throw new Stopped();
        });return;
      }
    }
    if(Set.of("Normal","TranscodeFail").contains(status))jdbc.update("UPDATE gcw_video_imports SET transcode_completed_at=COALESCE(transcode_completed_at,NOW(3)) WHERE id=? AND lease_token=?",job.get("id"),job.get("lease_token"));
    var terminal=jdbc.queryForMap("SELECT transcode_completed_at,transcode_verified_attempts FROM gcw_video_imports WHERE id=?",job.get("id"));
    if(terminal.get("transcode_completed_at")!=null){
      int attempts=Maps.integer(terminal.get("transcode_verified_attempts"),0);
      if(attempts>=3)throw new com.growthclub.common.ApiException(409,"vod_transcode_incomplete","转码已结束，但缺少可播放的 MP4 / HLS 输出，请检查模板后重试。");
      jdbc.update("UPDATE gcw_video_imports SET transcode_verified_attempts=transcode_verified_attempts+1 WHERE id=? AND lease_token=?",job.get("id"),job.get("lease_token"));
      change(job,"TRANSCODING",new int[]{5,30,120}[attempts]);return;
    }
    Long elapsed=jdbc.queryForObject("SELECT TIMESTAMPDIFF(SECOND,processing_started_at,NOW(3)) FROM gcw_video_imports WHERE id=?",Long.class,job.get("id"));
    if(elapsed!=null&&elapsed>86400)throw VodErrors.conflict("转码等待超过 24 小时，请检查云端任务后手动重试。");
    change(job,"TRANSCODING",elapsed==null||elapsed<300?15:elapsed<3600?60:300);
  }
  private void failed(Map<String,Object> job,Exception error){
    int retries=Maps.integer(job.get("retry_count"),0);boolean transientFailure=!(error instanceof ApiException a)||a.getStatus()>=500&&a.getStatus()!=507;
    boolean retry=transientFailure&&retries<3;int delay=new int[]{5,30,120,120}[Math.min(retries,3)];
    String code=error instanceof ApiException a?a.getErrorCode():"vod_transfer_failed";
    String message=error instanceof ApiException a?a.getMessage():"传输暂时失败，请检查网络、云端权限或存储状态后重试。";
    int changed=jdbc.update("UPDATE gcw_video_imports SET state=?,resume_state=?,retry_count=retry_count+1,next_attempt_at=TIMESTAMPADD(SECOND,?,NOW(3)),version=version+1,error_code=?,error_message=?,updated_at=NOW(3) WHERE id=? AND lease_token=? AND state=?",
        retry?job.get("state"):"FAILED",job.get("state"),delay,code,message,job.get("id"),job.get("lease_token"),job.get("state"));
    if(changed>0)log.warn("vod_import_failed importId={} assetId={} errorCode={} retry={}",job.get("id"),job.get("asset_id"),code,retry);
    if(changed>0&&!retry)jdbc.update("UPDATE gcw_vod_assets SET state='FAILED' WHERE id=? AND state='IMPORTING'",job.get("asset_id"));
  }
  private void cleanup()throws IOException{
    var rows=jdbc.queryForList("SELECT i.* FROM gcw_video_imports i JOIN gcw_vod_assets a ON a.id=i.asset_id WHERE i.environment=? AND a.environment=? AND i.cleaned_at IS NULL AND (i.lease_until IS NULL OR i.lease_until<NOW(3)) AND NOT EXISTS (SELECT 1 FROM gcw_media_uploads u WHERE u.id=i.local_upload_id AND u.lease_until>NOW(3)) AND NOT EXISTS (SELECT 1 FROM gcw_media_writes w WHERE w.session_id=i.local_upload_id AND w.lease_until>NOW(3)) AND (i.state='CANCELLED' OR (i.state='READY' AND i.ready_at<TIMESTAMPADD(DAY,?,NOW(3)))) LIMIT 20",props.environment(),props.environment(),-props.retentionDays());
    for(var job:rows){
      environment.check();var disk=locations.local(Maps.text(job.get("storage_location_id")));disk.checkVolume(true);Files.deleteIfExists(source(job));
      jdbc.update("DELETE FROM gcw_vod_parts WHERE import_id=?",job.get("id"));
      jdbc.update("UPDATE gcw_video_imports SET cleaned_at=NOW(3),reserved_bytes=0 WHERE id=? AND environment=?",job.get("id"),props.environment());
    }
  }
}
