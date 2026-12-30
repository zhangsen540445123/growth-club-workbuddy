package com.growthclub.vod;

import com.fasterxml.jackson.databind.JsonNode;
import com.growthclub.common.*;
import com.growthclub.media.*;
import com.growthclub.service.MemberService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

@Service
public class VodService {
  private final JdbcTemplate jdbc;
  private final VodProperties props;
  private final VodEnvironment environment;
  private final MeetingGateway meeting;
  private final VodCloud cloud;
  private final MediaDownload download;
  private final MediaProperties media;
  private final MediaUploads uploads;
  private final StorageLocations locations;
  private final MemberService member;
  private final com.growthclub.service.AuditService audit;
  private final TransactionTemplate tx;
  private final VodAvailability availability;
  public VodService(JdbcTemplate jdbc,VodProperties props,VodEnvironment environment,MeetingGateway meeting,VodCloud cloud,MediaDownload download,
      MediaProperties media,MediaUploads uploads,StorageLocations locations,MemberService member,com.growthclub.service.AuditService audit,PlatformTransactionManager manager,VodAvailability availability){
    this.jdbc=jdbc;this.props=props;this.environment=environment;this.meeting=meeting;this.cloud=cloud;this.download=download;
    this.media=media;this.uploads=uploads;this.locations=locations;this.member=member;this.audit=audit;this.availability=availability;tx=new TransactionTemplate(manager);
  }
  private void admin(){member.requirePermission("manage_courses");environment.check();}
  public Map<String,Object> configuration(){
    member.requirePermission("manage_courses");
    boolean bound=false;String error="";
    try{environment.configured();bound=true;}catch(ApiException e){error=e.getMessage();}
    return Maps.map("enabled",props.enabled(),"environment",props.environment(),"bound",bound,"workerEnabled",props.workerEnabled(),"message",error,"maxUploadBytes",media.getMaxBytes());
  }
  private void audit(String action,String target){var actor=com.growthclub.security.SecurityUtils.current();audit.log(actor.id(),actor.displayName(),action,"gcw_vod_assets",target,Maps.map("environment",props.environment()));}
  public Map<String,Object> initialize(){member.requirePermission("manage_courses");environment.validateSettings();cloud.verifyConfiguration();environment.initialize();audit("vod_initialize","1");return configuration();}
  public Map<String,Object> recordings(long start,long end,int page){admin();return meeting.list(start,end,page);}
  public List<Map<String,Object>> recordingFiles(String id){
    admin();return meeting.files(id).stream().map(f->{
      long size=f.size();
      if(size<=0&&!f.url().isBlank()){
        try{size=download.describe(f.url()).size();}
        catch(ApiException ignored){
          // Optional size metadata must not hide an otherwise importable recording.
        }
      }
      return Maps.map("id",f.id(),"name",f.name(),"size",Math.max(0,size),"canImport",!f.url().isBlank(),"hasTranscript",!f.transcriptUrl().isBlank());
    }).toList();
  }
  public Map<String,Object> create(String recordId,String fileId){
    admin();environment.configured();uploads.enabled();cloud.verifyConfiguration();
    var existing=jdbc.queryForList("SELECT i.id FROM gcw_video_imports i JOIN gcw_vod_assets a ON a.id=i.asset_id WHERE a.environment=? AND a.meeting_record_id=? AND a.record_file_id=? AND a.state NOT IN ('DELETED','CLOUD_DELETED')",props.environment(),recordId,fileId);
    if(!existing.isEmpty())return task(Maps.text(existing.getFirst().get("id")));
    var file=meeting.files(recordId).stream().filter(f->f.id().equals(fileId)).findFirst().orElseThrow(VodErrors::missing);
    var metadata=download.describe(file.url());long size=metadata.size();
    if(size<=0||size>media.getMaxBytes())throw VodErrors.invalid("录像超过单文件大小限制，或未获取到有效大小。");
    String id=tx.execute(status->{
      uploads.lockControl();environment.configured();
      var duplicate=jdbc.queryForList("SELECT i.id FROM gcw_video_imports i JOIN gcw_vod_assets a ON a.id=i.asset_id WHERE a.environment=? AND a.meeting_record_id=? AND a.record_file_id=? AND a.state NOT IN ('DELETED','CLOUD_DELETED')",props.environment(),recordId,fileId);
      if(!duplicate.isEmpty())return Maps.text(duplicate.getFirst().get("id"));
      long reserved=size+10*1024*1024L;
      long total=stagingReserved();
      if(total>props.stagingMaxBytes()-reserved)throw new ApiException(507,"vod_staging_full","中转空间额度不足，请处理失败任务或清理已完成的中转文件。");
      uploads.checkSpace(media.getDefaultLocation(),reserved);
      String asset=UUID.randomUUID().toString(),job=UUID.randomUUID().toString();
      jdbc.update("INSERT INTO gcw_vod_assets(id,environment,app_id,owner_id,category_id,template_group_id,name,meeting_record_id,record_file_id,size_bytes) VALUES(?,?,?,?,?,?,?,?,?,?)",
          asset,props.environment(),props.appId(),CourseMedia.owner(),props.categoryId(),props.templateGroupId(),file.name().substring(0,Math.min(255,file.name().length())),recordId,fileId,size);
      jdbc.update("INSERT INTO gcw_video_imports(id,asset_id,environment,storage_location_id,expected_bytes,reserved_bytes,source_validator,reference_id) VALUES(?,?,?,?,?,?,?,?)",
          job,asset,props.environment(),media.getDefaultLocation(),size,reserved,metadata.validator(),"growth-"+props.environment()+"-"+asset);
      return job;
    });
    audit("vod_import",id);return task(id);
  }
  private long stagingReserved(){
    return Objects.requireNonNull(jdbc.queryForObject("SELECT COALESCE(SUM(i.reserved_bytes+COALESCE(u.reserved_bytes,0)),0) FROM gcw_video_imports i LEFT JOIN gcw_media_uploads u ON u.id=i.local_upload_id WHERE i.cleaned_at IS NULL",Long.class));
  }
  private String localOwner(){return "vod-local:"+props.environment()+":"+com.growthclub.security.SecurityUtils.current().id();}
  public Map<String,Object> createLocal(Map<String,Object> input){
    admin();environment.configured();uploads.enabled();cloud.verifyConfiguration();
    String session=tx.execute(status->{
      uploads.lockControl();environment.configured();
      var upload=uploads.createVod(localOwner(),input);String uploadId=Maps.text(upload.get("id"));
      if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_video_imports WHERE local_upload_id=?",Integer.class,uploadId)>0)return uploadId;
      String asset=UUID.randomUUID().toString(),job=UUID.randomUUID().toString();
      jdbc.update("INSERT INTO gcw_vod_assets(id,environment,app_id,owner_id,category_id,template_group_id,name,source_type,size_bytes) VALUES(?,?,?,?,?,?,?,'LOCAL_UPLOAD',?)",asset,props.environment(),props.appId(),CourseMedia.owner(),props.categoryId(),props.templateGroupId(),upload.get("name"),upload.get("size"));
      jdbc.update("INSERT INTO gcw_video_imports(id,asset_id,environment,storage_location_id,state,resume_state,expected_bytes,reserved_bytes,reference_id,local_upload_id,transcript_state) VALUES(?,?,?,?,'WAITING_UPLOAD','WAITING_UPLOAD',?,0,?,?,'ABSENT')",job,asset,props.environment(),media.getDefaultLocation(),upload.get("size"),"growth-"+props.environment()+"-"+asset,uploadId);
      if(stagingReserved()>props.stagingMaxBytes())throw new ApiException(507,"vod_staging_full","中转空间额度不足，请处理失败任务或清理已完成的中转文件。");
      return uploadId;
    });
    audit("vod_local_upload",session);return localUpload(session);
  }
  public Map<String,Object> localUpload(String session){
    admin();var upload=uploads.get(localOwner(),session);
    var rows=jdbc.queryForList("SELECT i.id FROM gcw_video_imports i JOIN gcw_vod_assets a ON a.id=i.asset_id JOIN gcw_media_uploads u ON u.id=i.local_upload_id WHERE i.local_upload_id=? AND i.environment=? AND a.environment=? AND a.app_id=? AND a.source_type='LOCAL_UPLOAD' AND u.purpose='VOD_IMPORT'",session,props.environment(),props.environment(),props.appId());
    if(rows.size()!=1)throw VodErrors.missing();
    upload.put("importId",rows.getFirst().get("id"));return upload;
  }
  public Map<String,Object> localPart(String session,int index,long length,String hash,InputStream input){
    localUpload(session);environment.configured();return uploads.put(localOwner(),session,index,length,hash,input);
  }
  public Map<String,Object> completeLocal(String session){localUpload(session);environment.configured();uploads.complete(localOwner(),session);return localUpload(session);}
  public Map<String,Object> cancelLocal(String session){
    var upload=localUpload(session);var task=task(Maps.text(upload.get("importId")));
    if(!"CANCELLED".equals(task.get("state")))action(Maps.text(task.get("id")),"cancel",Maps.integer(task.get("version"),0));
    return localUpload(session);
  }
  static String id(String id){try{if(!UUID.fromString(id).toString().equals(id))throw new IllegalArgumentException();return id;}catch(Exception e){throw VodErrors.missing();}}
  Map<String,Object> asset(String id,boolean lock){
    environment.check();
    var rows=jdbc.queryForList("SELECT a.*,i.reference_id FROM gcw_vod_assets a JOIN gcw_video_imports i ON i.asset_id=a.id WHERE a.id=? AND a.environment=? AND a.app_id=?"+(lock?" FOR UPDATE":""),id(id),props.environment(),props.appId());
    if(rows.isEmpty())throw VodErrors.missing();return rows.getFirst();
  }
  Map<String,Object> job(String id){
    environment.check();var rows=jdbc.queryForList("SELECT i.*,a.name,a.source_type,a.state AS asset_state,a.video_id,a.meeting_record_id,a.record_file_id,a.category_id,a.template_group_id,a.app_id,u.owner_id AS upload_owner,u.state AS local_upload_state,u.cleanup_state AS local_cleanup_state,u.stored_bytes AS received_bytes FROM gcw_video_imports i JOIN gcw_vod_assets a ON a.id=i.asset_id LEFT JOIN gcw_media_uploads u ON u.id=i.local_upload_id WHERE i.id=? AND i.environment=? AND a.environment=? AND a.app_id=?",id(id),props.environment(),props.environment(),props.appId());
    if(rows.isEmpty())throw VodErrors.missing();return rows.getFirst();
  }
  private Map<String,Object> publicTask(Map<String,Object> row){
    var value=new LinkedHashMap<String,Object>();
    for(String key:List.of("id","asset_id","asset_state","name","source_type","state","resume_state","version","local_upload_id","local_upload_state","received_bytes","expected_bytes","downloaded_bytes","uploaded_bytes","retry_count","error_code","error_message","transcript_state","transcript_error","ready_at","cleaned_at","created_at","updated_at"))value.put(Maps.camelKey(key),Maps.dateValue(row.get(key)));
    value.put("canUpload",localOwner().equals(row.get("upload_owner"))&&"UPLOADING".equals(row.get("local_upload_state")));
    boolean local="LOCAL_UPLOAD".equals(row.get("source_type"));
    boolean localInvalid=Set.of("CANCELLED","EXPIRED","INVALIDATED").contains(Maps.text(row.get("local_upload_state")))
        ||!"READY".equals(row.get("local_upload_state"))&&!"PENDING".equals(row.get("local_cleanup_state"));
    value.put("canResume",!local||!localInvalid);
    return value;
  }
  public Map<String,Object> task(String id){admin();return publicTask(job(id));}
  public Map<String,Object> tasks(int page){
    admin();int p=Math.max(1,page);var rows=jdbc.queryForList("SELECT i.*,a.name,a.source_type,a.state AS asset_state,u.owner_id AS upload_owner,u.state AS local_upload_state,u.cleanup_state AS local_cleanup_state,u.stored_bytes AS received_bytes FROM gcw_video_imports i JOIN gcw_vod_assets a ON a.id=i.asset_id LEFT JOIN gcw_media_uploads u ON u.id=i.local_upload_id WHERE i.environment=? AND a.environment=? ORDER BY i.created_at DESC LIMIT 20 OFFSET ?",props.environment(),props.environment(),(p-1)*20);
    return Maps.map("items",rows.stream().map(this::publicTask).toList(),"page",p,"total",jdbc.queryForObject("SELECT COUNT(*) FROM gcw_video_imports WHERE environment=?",Long.class,props.environment()));
  }
  public Map<String,Object> assets(int page,boolean ready){
    admin();int p=Math.max(1,page);String condition=ready?" AND a.state='READY'":" AND a.state<>'DELETED'";
    var rows=jdbc.queryForList("SELECT a.id,a.name,a.source_type AS sourceType,a.state,a.unavailable_reason AS unavailableReason,a.cloud_checked_at AS cloudCheckedAt,a.duration_seconds AS duration,a.width,a.height,a.size_bytes AS size,a.created_at AS createdAt,i.transcript_state AS transcriptState,(SELECT COUNT(*) FROM gcw_courses c WHERE c.vod_asset_id=a.id) AS courseCount FROM gcw_vod_assets a JOIN gcw_video_imports i ON i.asset_id=a.id WHERE a.environment=? AND a.app_id=?"+condition+" ORDER BY a.created_at DESC LIMIT 20 OFFSET ?",props.environment(),props.appId(),(p-1)*20);
    return Maps.map("items",Maps.jsonList(rows),"page",p,"total",jdbc.queryForObject("SELECT COUNT(*) FROM gcw_vod_assets a WHERE a.environment=? AND a.app_id=?"+condition,Long.class,props.environment(),props.appId()));
  }
  public Map<String,Object> action(String id,String action,int version){
    admin();var result=tx.execute(status->{
      uploads.lockControl();var job=job(id);String state=Maps.text(job.get("state"));
      if(Set.of("CLOUD_DELETED","DELETED","DELETING").contains(job.get("asset_state")))throw VodErrors.conflict("云端视频已删除或正在删除，请重新导入并替换视频。");
      if(Maps.integer(job.get("version"),0)!=version)throw VodErrors.conflict("任务状态已更新，请刷新后操作。");
      String next;
      switch(action){
        case "pause"->{if(!Set.of("WAITING_UPLOAD","ASSEMBLING","QUEUED","DOWNLOADING","UPLOADING","TRANSCODING").contains(state))throw VodErrors.conflict("当前任务不可暂停。");next="PAUSED";}
        case "resume","retry"->{if(!Set.of("PAUSED","FAILED").contains(state)||job.get("cleaned_at")!=null||Boolean.FALSE.equals(publicTask(job).get("canResume")))throw VodErrors.conflict("当前任务不可继续，请重新上传视频。");next=Maps.keep(job.get("resume_state"),"QUEUED");}
        case "cancel"->{if(Set.of("READY","CANCELLED").contains(state))throw VodErrors.conflict("当前任务已结束。");next="CANCELLED";}
        default->throw VodErrors.invalid("任务操作无效。");
      }
      jdbc.update("UPDATE gcw_video_imports SET state=?,resume_state=?,version=version+1,retry_count=0,next_attempt_at=NOW(3),error_code=NULL,error_message=NULL,updated_at=NOW(3) WHERE id=?",
          next,action.equals("pause")?state:job.get("resume_state"),id);
      if(job.get("local_upload_id")!=null){
        if(next.equals("CANCELLED"))jdbc.update("UPDATE gcw_media_uploads SET state=IF(state='READY',state,'CANCELLED'),reserved_bytes=0,updated_at=NOW(3) WHERE id=?",job.get("local_upload_id"));
        else if(next.equals("PAUSED")&&state.equals("ASSEMBLING"))jdbc.update("UPDATE gcw_media_uploads SET state='QUEUED' WHERE id=? AND state='PROCESSING'",job.get("local_upload_id"));
        else if(next.equals("ASSEMBLING"))jdbc.update("UPDATE gcw_media_uploads SET state='QUEUED',error_code=NULL,error_message=NULL WHERE id=? AND cleanup_state='PENDING'",job.get("local_upload_id"));
      }
      if(state.equals("FAILED")&&Set.of("resume","retry").contains(action))jdbc.update("UPDATE gcw_video_imports SET transcode_completed_at=NULL,transcode_verified_attempts=0 WHERE id=?",id);
      if(next.equals("CANCELLED"))jdbc.update("UPDATE gcw_vod_assets SET state='CANCELLED' WHERE id=?",job.get("asset_id"));
      else if(!next.equals("PAUSED"))jdbc.update("UPDATE gcw_vod_assets SET state='IMPORTING' WHERE id=? AND state='FAILED'",job.get("asset_id"));
      return publicTask(job(id));
    });audit("vod_"+action,Maps.text(result.get("assetId")));return result;
  }
  public Map<String,Object> retryTranscript(String id){
    admin();var job=job(id);
    if("LOCAL_UPLOAD".equals(job.get("source_type")))throw VodErrors.invalid("本地上传视频不包含腾讯会议 TXT 资料。");
    if(!Set.of("READY","FAILED").contains(Maps.text(job.get("state"))))throw VodErrors.conflict("请等待视频任务完成后重试资料。");
    jdbc.update("UPDATE gcw_video_imports SET transcript_state='PENDING',transcript_error=NULL,next_attempt_at=NOW(3),version=version+1 WHERE id=? AND environment=?",id,props.environment());
    audit("vod_retry_transcript",Maps.text(job.get("asset_id")));return publicTask(job(id));
  }
  public void validateCourse(String assetId){
    member.requirePermission("manage_courses");var a=asset(assetId,true);
    if(!"READY".equals(a.get("state")))throw VodErrors.conflict("仅能关联已经转码并验证可播放的 VOD 视频。");
  }
  void verifyCloud(Map<String,Object> a,JsonNode info){
    VodAvailability.verifyCloud(props,a,info);
  }
  public Map<String,Object> playback(String assetId,boolean admin,boolean canDownload,boolean downloadPurpose){
    if(admin)member.requirePermission("manage_courses");else member.requireActiveMember();
    if(downloadPurpose&&!canDownload&&!admin)throw ApiException.forbidden("vod_download_disabled","该课程未开放视频下载。");
    var a=asset(assetId,false);VodAvailability.requireAvailable(a);
    String videoId=Maps.text(a.get("video_id"));var info=cloud.info(videoId,null);
    if(VodAvailability.absent(info)){availability.requestCheck(a);throw VodErrors.unavailable("vod_video_unavailable","视频暂不可用，请联系团队更换视频。");}
    verifyCloud(a,info);
    if(!"Normal".equals(info.path("Status").asText())){availability.requestCheck(a);throw VodErrors.unavailable("vod_video_unavailable","视频暂不可用，请稍后重试。");}
    var variants=cloud.playback(videoId);String preferred=admin||downloadPurpose?"mp4":"m3u8";
    var choice=variants.stream().filter(v->v.format().equals(preferred)).findFirst().orElseGet(()->variants.stream().filter(v->v.format().equals("mp4")||!downloadPurpose&&v.format().equals("m3u8")).findFirst().orElseThrow(()->{availability.requestCheck(a);return VodErrors.unavailable("vod_video_unavailable","视频暂不可用，请联系团队更换视频。");}));
    VodAvailability.requireAvailable(asset(assetId,false));
    return Maps.map("url",choice.url(),"contentType",choice.format().equals("m3u8")?"application/vnd.apple.mpegurl":"video/mp4","sourceType","VOD",
        "expiresAt",Instant.now().plusSeconds(props.authSeconds()-10).toString(),"variants",variants,"subtitles",List.of(),"canDownload",canDownload||admin);
  }
  public String transcript(String assetId){
    admin();var a=asset(assetId,false);var rows=jdbc.queryForList("SELECT * FROM gcw_video_imports WHERE asset_id=? AND environment=?",assetId,props.environment());
    if(rows.isEmpty()||!"READY".equals(rows.getFirst().get("transcript_state")))throw VodErrors.missing();
    var j=rows.getFirst();var disk=locations.local(Maps.text(j.get("storage_location_id")));disk.checkVolume(false);
    try{return Files.readString(disk.resolve("internal/vod/"+props.environment()+"/"+assetId+".txt"),StandardCharsets.UTF_8);}catch(IOException e){throw VodErrors.unavailable("vod_transcript_missing","内部 TXT 资料暂不可用。");}
  }
  public Map<String,Object> remove(String assetId){
    admin();var a=tx.execute(status->{
      uploads.lockControl();var row=asset(assetId,true);
      if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_courses WHERE vod_asset_id=?",Long.class,assetId)>0)throw VodErrors.conflict("该视频仍有关联课程，请先解除关联。");
      if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_video_imports WHERE asset_id=? AND lease_until>NOW(3)",Long.class,assetId)>0)throw VodErrors.conflict("后台传输正在结束，请稍后刷新再删除。");
      if(!Set.of("READY","DELETING","FAILED","CANCELLED","CLOUD_DELETED","UNAVAILABLE").contains(Maps.text(row.get("state"))))throw VodErrors.conflict("请先取消导入任务，再删除资源。");
      if("CLOUD_DELETED".equals(row.get("state"))){
        jdbc.update("UPDATE gcw_vod_assets SET state='DELETED',updated_at=NOW(3) WHERE id=?",assetId);
        jdbc.update("UPDATE gcw_video_imports SET state='CANCELLED',version=version+1,lease_token=NULL,lease_until=NULL WHERE asset_id=?",assetId);
        return row;
      }
      jdbc.update("UPDATE gcw_vod_assets SET state='DELETING',updated_at=NOW(3) WHERE id=?",assetId);return row;
    });
    if("CLOUD_DELETED".equals(a.get("state"))){audit("vod_delete",assetId);return Maps.map("ok",true);}
    String cloudId=Maps.text(a.get("video_id"));
    var info=cloud.info(cloudId,Maps.text(a.get("reference_id")));
    if(!info.isMissingNode()&&!info.isEmpty()){verifyCloud(a,info);cloud.delete(info.path("VideoId").asText());}
    tx.executeWithoutResult(status->{uploads.lockControl();environment.check();jdbc.update("UPDATE gcw_vod_assets SET state='DELETED',updated_at=NOW(3) WHERE id=? AND environment=?",assetId,props.environment());jdbc.update("UPDATE gcw_video_imports SET state='CANCELLED',version=version+1,lease_token=NULL,lease_until=NULL WHERE asset_id=?",assetId);});
    audit("vod_delete",assetId);return Maps.map("ok",true);
  }
}
