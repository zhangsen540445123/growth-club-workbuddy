package com.growthclub.media;

import com.growthclub.common.*;
import com.growthclub.mapper.FileMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;

@Service
public class MediaJobs {
  private static final Logger log=LoggerFactory.getLogger(MediaJobs.class);
  private final JdbcTemplate jdbc;
  private final MediaProperties props;
  private final MediaUploads uploads;
  private final StorageLocations locations;
  private final DatabaseMutex mutex;
  private final SharedBlobStore blobs;
  private final FileMapper files;
  private final MediaProbe probe;
  private final TransactionTemplate tx;
  public MediaJobs(JdbcTemplate jdbc,MediaProperties props,MediaUploads uploads,StorageLocations locations,DatabaseMutex mutex,SharedBlobStore blobs,FileMapper files,MediaProbe probe,PlatformTransactionManager manager){
    this.jdbc=jdbc;this.props=props;this.uploads=uploads;this.locations=locations;this.mutex=mutex;this.blobs=blobs;this.files=files;this.probe=probe;tx=new TransactionTemplate(manager);
  }
  @Scheduled(fixedDelayString="${app.media.worker-delay-ms:1000}")
  public void processNext(){
    if(!props.isEnabled())return;
    try(var worker=mutex.acquire("media-worker",0)){
      String token=UUID.randomUUID().toString();
      Map<String,Object> row=tx.execute(status->{
        uploads.lockControl();
        var pending=jdbc.queryForList("SELECT u.* FROM gcw_media_uploads u WHERE (u.state='QUEUED' OR u.state='PROCESSING') AND (u.lease_until IS NULL OR u.lease_until<=NOW(3)) AND u.cleanup_state='PENDING' AND (u.purpose='MEDIA_ASSET' OR EXISTS (SELECT 1 FROM gcw_video_imports i JOIN gcw_vod_assets a ON a.id=i.asset_id JOIN gcw_vod_environment e ON BINARY e.environment=BINARY a.environment AND BINARY e.app_id=BINARY a.app_id WHERE i.local_upload_id=u.id AND i.state='ASSEMBLING' AND a.state='IMPORTING' AND e.operations_paused=0)) ORDER BY u.created_at LIMIT 1 FOR UPDATE");
        if(pending.isEmpty())return null;
        var r=pending.getFirst();
        jdbc.update("UPDATE gcw_media_uploads SET state='PROCESSING',lease_token=?,lease_until=TIMESTAMPADD(SECOND,120,NOW(3)),assembly_bytes=0,error_code=NULL,error_message=NULL,updated_at=NOW(3) WHERE id=?",token,r.get("id"));return r;
      });
      if(row!=null)assemble(row,token,worker);
    }catch(ApiException e){if(!Set.of("media_busy","media_maintenance").contains(e.getErrorCode()))log.warn("media_worker_unavailable code={}",e.getErrorCode());}
    catch(Exception e){log.error("media_worker_failed type={}",e.getClass().getSimpleName());}
  }
  private void assemble(Map<String,Object> row,String token,DatabaseMutex.Lock worker){
    String session=Maps.text(row.get("id")),location=Maps.text(row.get("storage_location_id"));
    String previous=MDC.get("sessionId");MDC.put("sessionId",session);
    try {
      var disk=locations.local(location);disk.checkVolume(true);
      Path dir=disk.resolve("staging/assembly/"+session);removeTree(dir);Files.createDirectories(dir);
      Path merged=dir.resolve(token+".part");
      var totalDigest=MediaDigests.sha256();long received=0,tick=System.nanoTime();
      var parts=jdbc.queryForList("SELECT * FROM gcw_media_parts WHERE session_id=? ORDER BY part_index",session);
      if(parts.size()!=MediaUploads.number(row,"part_count"))throw MediaUploads.invalid("上传分片不完整，请重新上传。");
      try(var out=FileChannel.open(merged,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){
        for(int index=0;index<parts.size();index++){
          var part=parts.get(index);var digest=MediaDigests.sha256();long count=0;
          if(MediaUploads.number(part,"part_index")!=index)throw MediaUploads.invalid("上传分片顺序不完整。");
          try(var in=Files.newInputStream(disk.resolve("staging/uploads/"+session+"/parts/"+index+".part"))){
            byte[] buffer=new byte[65536];int n;
            while((n=in.read(buffer))!=-1){
              count+=n;received+=n;
              if(count>uploads.partLength(row,index)||received>MediaUploads.number(row,"expected_size"))throw MediaUploads.invalid("上传文件大小校验失败。");
              digest.update(buffer,0,n);totalDigest.update(buffer,0,n);ByteBuffer block=ByteBuffer.wrap(buffer,0,n);while(block.hasRemaining())out.write(block);
              if(System.nanoTime()-tick>1_000_000_000L){heartbeat(session,token,received,location);worker.check();tick=System.nanoTime();}
            }
          }
          if(count!=uploads.partLength(row,index)||!MediaDigests.hex(digest.digest()).equals(part.get("sha256")))throw MediaUploads.invalid("上传分片内容校验失败，请重新上传。");
        }out.force(true);
      }
      if(received!=MediaUploads.number(row,"expected_size")||!MediaDigests.hex(totalDigest.digest()).equals(row.get("expected_sha256")))throw MediaUploads.invalid("完整文件摘要校验失败，请重新上传。");
      long size=received;
      Runnable keepAlive=()->{heartbeat(session,token,size,location);worker.check();};
      keepAlive.run();var info=probe.inspect(merged,keepAlive);
      if("VOD_IMPORT".equals(row.get("purpose"))){publishVod(row,token,merged,info,keepAlive);return;}
      String assetId=UUID.randomUUID().toString();
      blobs.publish(merged,Maps.text(row.get("expected_sha256")),size,location,keepAlive,blob->{
        uploads.lockControl();
        var current=uploads.row(session,true);
        if(!"PROCESSING".equals(current.get("state"))||!token.equals(current.get("lease_token")))throw MediaUploads.conflict("视频处理任务已失效。");
        var file=Maps.map("ownerUserId",row.get("owner_id"),"kind","video","originalName",row.get("original_name"),"contentType","video/mp4","sizeBytes",size,
            "storagePath","media/"+assetId+".mp4","accessKey",UUID.randomUUID().toString().replace("-",""),"visibility","course","blobId",blob.get("id"));
        files.insert(file);
        jdbc.update("INSERT INTO gcw_media_assets(id,owner_id,file_id,status,original_name,duration_seconds,width,height,video_codec,audio_codec) VALUES(?,?,?,'READY',?,?,?,?,?,?)",assetId,row.get("owner_id"),file.get("id"),row.get("original_name"),info.duration(),info.width(),info.height(),info.videoCodec(),info.audioCodec());
        jdbc.update("UPDATE gcw_media_uploads SET state='READY',asset_id=?,reserved_bytes=0,lease_token=NULL,lease_until=NULL,updated_at=NOW(3) WHERE id=?",assetId,session);return assetId;
      });
      log.info("media_asset_ready sessionId={} assetId={} bytes={}",session,assetId,size);
    }catch(Exception e){
      String code=e instanceof ApiException api?api.getErrorCode():"media_processing_failed";
      String message=e instanceof ApiException api?api.getMessage():"视频合并或保存失败，请检查存储后重新上传。";
      tx.executeWithoutResult(status->{
        uploads.lockControl();
        boolean local="VOD_IMPORT".equals(row.get("purpose"));
        boolean fatal=Set.of("invalid_media","media_incompatible").contains(code);
        int changed=jdbc.update("UPDATE gcw_media_uploads SET state='FAILED',reserved_bytes=IF(?,reserved_bytes,0),assembly_bytes=0,error_code=?,error_message=?,lease_token=NULL,lease_until=NULL,updated_at=NOW(3) WHERE id=? AND state='PROCESSING' AND lease_token=?",local&&!fatal,code,message,session,token);
        if(local&&changed==1){
          jdbc.update("UPDATE gcw_video_imports SET state='FAILED',resume_state='ASSEMBLING',error_code=?,error_message=?,version=version+1,updated_at=NOW(3) WHERE local_upload_id=? AND state='ASSEMBLING'",code,message,session);
          jdbc.update("UPDATE gcw_vod_assets a JOIN gcw_video_imports i ON i.asset_id=a.id SET a.state='FAILED' WHERE i.local_upload_id=? AND i.state='FAILED' AND a.state='IMPORTING'",session);
        }
      });
      log.warn("media_processing_failed sessionId={} code={} type={}",session,code,e.getClass().getSimpleName());
    }finally{
      jdbc.update("UPDATE gcw_media_uploads SET lease_token=NULL,lease_until=NULL WHERE id=? AND lease_token=?",session,token);
      cleanupSession(session,false);
      if(previous==null)MDC.remove("sessionId");else MDC.put("sessionId",previous);
    }
  }
  private void publishVod(Map<String,Object> row,String token,Path merged,MediaProbe.Info info,Runnable keepAlive){
    String session=Maps.text(row.get("id"));keepAlive.run();
    tx.executeWithoutResult(status->{
      uploads.lockControl();var current=uploads.row(session,true);
      if(!"PROCESSING".equals(current.get("state"))||!token.equals(current.get("lease_token")))throw MediaUploads.conflict("视频处理任务已失效。");
      var jobs=jdbc.queryForList("SELECT i.* FROM gcw_video_imports i JOIN gcw_vod_assets a ON a.id=i.asset_id JOIN gcw_vod_environment e ON BINARY e.environment=BINARY a.environment AND BINARY e.app_id=BINARY a.app_id WHERE i.local_upload_id=? AND i.state='ASSEMBLING' AND a.state='IMPORTING' AND e.operations_paused=0 FOR UPDATE",session);
      if(jobs.size()!=1)throw MediaUploads.conflict("视频导入已暂停或结束。");
      var job=jobs.getFirst();var disk=locations.local(Maps.text(row.get("storage_location_id")));disk.checkVolume(true);
      Path dest=disk.resolve("staging/vod/"+job.get("environment")+"/"+job.get("id")+".mp4");
      try{Files.createDirectories(dest.getParent());Files.move(merged,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
      catch(IOException e){throw new IllegalStateException("Could not hand off VOD source",e);}
      long size=MediaUploads.number(row,"expected_size");
      jdbc.update("UPDATE gcw_video_imports SET state='UPLOADING',resume_state='UPLOADING',downloaded_bytes=expected_bytes,sha256=?,reserved_bytes=?,next_attempt_at=NOW(3),version=version+1,error_code=NULL,error_message=NULL,updated_at=NOW(3) WHERE id=?",row.get("expected_sha256"),size+10*1024*1024L,job.get("id"));
      jdbc.update("UPDATE gcw_vod_assets SET duration_seconds=?,width=?,height=?,updated_at=NOW(3) WHERE id=?",info.duration(),info.width(),info.height(),job.get("asset_id"));
      jdbc.update("UPDATE gcw_media_uploads SET state='READY',reserved_bytes=0,lease_token=NULL,lease_until=NULL,updated_at=NOW(3) WHERE id=?",session);
    });
  }
  private void heartbeat(String session,String token,long bytes,String location){
    uploads.available();locations.local(location).checkVolume(true);
    if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_uploads u WHERE u.id=? AND u.purpose='VOD_IMPORT' AND NOT EXISTS (SELECT 1 FROM gcw_video_imports i JOIN gcw_vod_assets a ON a.id=i.asset_id JOIN gcw_vod_environment e ON BINARY e.environment=BINARY a.environment AND BINARY e.app_id=BINARY a.app_id WHERE i.local_upload_id=u.id AND i.state='ASSEMBLING' AND a.state='IMPORTING' AND e.operations_paused=0)",Integer.class,session)>0)throw MediaUploads.conflict("视频导入已暂停或结束。");
    if(jdbc.update("UPDATE gcw_media_uploads SET lease_until=TIMESTAMPADD(SECOND,120,NOW(3)),assembly_bytes=? WHERE id=? AND state='PROCESSING' AND lease_token=? AND lease_until>NOW(3) AND cleanup_state='PENDING'",bytes,session,token)!=1)throw MediaUploads.conflict("视频处理租约失效，任务将自动恢复。");
    uploads.checkSpace(location,0);
  }
  @Scheduled(fixedDelayString="${app.media.cleanup-delay-ms:3600000}",initialDelayString="${app.media.cleanup-initial-delay-ms:5000}")
  public void expire(){cleanupBatch(true);}
  @Scheduled(fixedDelayString="${app.media.terminal-cleanup-delay-ms:15000}")
  public void cleanupFinished(){cleanupBatch(false);}
  private void cleanupBatch(boolean expired){
    if(!props.isEnabled())return;
    try{
      uploads.available();
      var rows=jdbc.queryForList("SELECT id FROM gcw_media_uploads WHERE cleanup_state<>'DONE' AND (state IN ('READY','CANCELLED','FAILED','EXPIRED','INVALIDATED')"+(expired?" OR (state='UPLOADING' AND expires_at<=NOW(3))":"")+") ORDER BY updated_at LIMIT 100");
      for(var row:rows)cleanupSession(Maps.text(row.get("id")),expired);
      jdbc.update("DELETE FROM gcw_media_grants WHERE expires_at<NOW(3)");
    }catch(Exception e){log.warn("media_cleanup_unavailable type={}",e.getClass().getSimpleName());}
  }
  public void cleanupSession(String session,boolean expired){
    String token=UUID.randomUUID().toString();
    try(var lock=mutex.acquire("media-staging-cleanup",0)){
      Map<String,Object> claimed=tx.execute(status->{
        uploads.lockControl();var r=uploads.row(session,true);
        if("DONE".equals(r.get("cleanup_state")))return null;
        if("CLAIMED".equals(r.get("cleanup_state"))&&jdbc.queryForObject("SELECT cleanup_until>NOW(3) FROM gcw_media_uploads WHERE id=?",Boolean.class,session))return null;
        String state=Maps.text(r.get("state"));
        if(r.get("lease_until")!=null&&jdbc.queryForObject("SELECT lease_until>NOW(3) FROM gcw_media_uploads WHERE id=?",Boolean.class,session))return null;
        if("VOD_IMPORT".equals(r.get("purpose"))&&"FAILED".equals(state)&&MediaUploads.number(r,"reserved_bytes")>0)return null;
        if("UPLOADING".equals(state)){
          if(!expired||!jdbc.queryForObject("SELECT expires_at<=NOW(3) FROM gcw_media_uploads WHERE id=?",Boolean.class,session))return null;
        }else if(!Set.of("READY","CANCELLED","FAILED","EXPIRED","INVALIDATED").contains(state))return null;
        if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_writes WHERE session_id=? AND lease_until>NOW(3)",Integer.class,session)>0)return null;
        jdbc.update("UPDATE gcw_media_uploads SET state=IF(state='UPLOADING','EXPIRED',state),cleanup_state='CLAIMED',cleanup_token=?,cleanup_until=TIMESTAMPADD(SECOND,120,NOW(3)),reserved_bytes=0 WHERE id=?",token,session);return r;
      });
      if(claimed==null)return;
      var disk=locations.local(Maps.text(claimed.get("storage_location_id")));disk.checkVolume(true);
      // Only these two UUID-scoped staging directories are eligible for automatic deletion.
      removeTree(disk.resolve("staging/uploads/"+MediaUploads.id(session)));
      lock.check();disk.checkVolume(true);removeTree(disk.resolve("staging/assembly/"+session));
      tx.executeWithoutResult(status->{
        uploads.lockControl();
        jdbc.update("DELETE FROM gcw_media_writes WHERE session_id=?",session);
        jdbc.update("UPDATE gcw_media_uploads SET cleanup_state='DONE',cleanup_token=NULL,cleanup_until=NULL,cleanup_error=NULL WHERE id=? AND cleanup_token=?",session,token);
        if("VOD_IMPORT".equals(claimed.get("purpose"))){
          jdbc.update("UPDATE gcw_video_imports i JOIN gcw_media_uploads u ON u.id=i.local_upload_id SET i.state='FAILED',i.resume_state=NULL,i.error_code='media_expired',i.error_message='上传任务已过期或作废，请重新上传。',i.version=i.version+1 WHERE u.id=? AND u.state IN ('EXPIRED','INVALIDATED') AND i.state IN ('WAITING_UPLOAD','ASSEMBLING','PAUSED')",session);
          jdbc.update("UPDATE gcw_vod_assets a JOIN gcw_video_imports i ON i.asset_id=a.id SET a.state='FAILED' WHERE i.local_upload_id=? AND i.state='FAILED' AND a.state='IMPORTING'",session);
        }
      });
      log.info("media_staging_cleaned sessionId={}",session);
    }catch(ApiException e){if(!"media_busy".equals(e.getErrorCode()))cleanupFailure(session,token,e);}
    catch(Exception e){cleanupFailure(session,token,e);}
  }
  private void cleanupFailure(String session,String token,Exception e){
    jdbc.update("UPDATE gcw_media_uploads SET cleanup_state='PENDING',cleanup_token=NULL,cleanup_until=NULL,cleanup_error=? WHERE id=? AND cleanup_token=?",e.getClass().getSimpleName(),session,token);
    log.warn("media_staging_cleanup_failed sessionId={} type={}",session,e.getClass().getSimpleName());
  }
  static void removeTree(Path dir)throws IOException{
    if(!Files.exists(dir,LinkOption.NOFOLLOW_LINKS))return;
    if(Files.isSymbolicLink(dir))throw new IOException("Refusing symlink cleanup");
    Files.walkFileTree(dir,new SimpleFileVisitor<>(){
      @Override public FileVisitResult visitFile(Path path,java.nio.file.attribute.BasicFileAttributes attrs)throws IOException{
        if(attrs.isSymbolicLink())throw new IOException("Refusing symlink cleanup");Files.delete(path);return FileVisitResult.CONTINUE;
      }
      @Override public FileVisitResult postVisitDirectory(Path path,IOException error)throws IOException{if(error!=null)throw error;Files.delete(path);return FileVisitResult.CONTINUE;}
    });
  }
}
