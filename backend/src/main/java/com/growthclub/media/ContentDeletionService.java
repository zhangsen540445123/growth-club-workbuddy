package com.growthclub.media;

import com.growthclub.common.*;
import com.growthclub.security.SecurityUtils;
import com.growthclub.service.*;
import com.growthclub.vod.*;
import jakarta.annotation.PreDestroy;
import org.slf4j.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class ContentDeletionService implements AutoCloseable {
  private static final Logger log=LoggerFactory.getLogger(ContentDeletionService.class);
  private final JdbcTemplate db;
  private final MediaUploads uploads;
  private final DatabaseMutex mutex;
  private final StorageLocations locations;
  private final VodProperties props;
  private final VodEnvironment environment;
  private final VodCloud cloud;
  private final MemberService member;
  private final AuditService audit;
  private final TransactionTemplate tx;
  private final AtomicBoolean busy=new AtomicBoolean();
  private final ExecutorService executor=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("media-delete").factory());
  public ContentDeletionService(JdbcTemplate db,MediaUploads uploads,DatabaseMutex mutex,StorageLocations locations,VodProperties props,
      VodEnvironment environment,VodCloud cloud,MemberService member,AuditService audit,PlatformTransactionManager manager){
    this.db=db;this.uploads=uploads;this.mutex=mutex;this.locations=locations;this.props=props;this.environment=environment;this.cloud=cloud;this.member=member;this.audit=audit;tx=new TransactionTemplate(manager);
  }
  private static ApiException missing(){return ApiException.notFound("not_found","记录不存在。");}
  private static ApiException changed(){return new ApiException(409,"delete_preview_changed","关联或内容已变化，请重新查看删除提示后确认。");}
  private Map<String,Object> course(long id){var rows=db.queryForList("SELECT * FROM gcw_courses WHERE id=?",id);if(rows.isEmpty())throw missing();return rows.getFirst();}
  private Map<String,Object> vod(String id){
    environment.check();var rows=db.queryForList("SELECT a.*,i.id AS import_id,i.reference_id,i.version AS import_version,i.hidden_at FROM gcw_vod_assets a JOIN gcw_video_imports i ON i.asset_id=a.id WHERE a.id=? AND a.environment=? AND a.app_id=?",MediaUploads.id(id),props.environment(),props.appId());
    if(rows.isEmpty())throw missing();return rows.getFirst();
  }
  private Map<String,Object> task(String id){var rows=db.queryForList("SELECT asset_id FROM gcw_video_imports WHERE id=? AND environment=?",MediaUploads.id(id),props.environment());if(rows.isEmpty())throw missing();return vod(Maps.text(rows.getFirst().get("asset_id")));}
  private Map<String,Object> localAsset(String id){
    var rows=db.queryForList("SELECT a.* FROM gcw_media_assets a WHERE a.id=? AND (a.owner_id=? OR EXISTS(SELECT 1 FROM gcw_courses c WHERE c.media_asset_id=a.id AND c.deleted_at IS NULL))",MediaUploads.id(id),CourseMedia.owner());
    if(rows.isEmpty())throw missing();return rows.getFirst();
  }
  private List<Map<String,Object>> references(String type,String id,Long excluded){
    if(id==null||id.isBlank())return List.of();
    String column="VOD".equals(type)?"vod_asset_id":"media_asset_id";
    return db.queryForList("SELECT id,title,published,updated_at FROM gcw_courses WHERE "+column+"=? AND deleted_at IS NULL"+(excluded==null?"":" AND id<>?")+" ORDER BY id",excluded==null?new Object[]{id}:new Object[]{id,excluded});
  }
  private long qaReferences(String type,String id){return !"UPLOAD".equals(type)||id==null||id.isBlank()?0:db.queryForObject("SELECT COUNT(*) FROM gcw_qa_materials WHERE kind='replay' AND JSON_UNQUOTE(JSON_EXTRACT(payload,'$.mediaAssetId'))=?",Long.class,id);}
  private Map<String,Object> impact(String kind,String id){
    String source,asset="",title;Object stamp;Long excluded=null;boolean deleted=false,removeTaskOnly=false;Map<String,Object> history=new LinkedHashMap<>();
    if("course".equals(kind)){
      long cid=Long.parseLong(id);var c=course(cid);source=Maps.text(c.get("source_type"));asset=Maps.text(c.get("VOD".equals(source)?"vod_asset_id":"media_asset_id"));title=Maps.text(c.get("title"));stamp=c.toString();excluded=cid;deleted=c.get("deleted_at")!=null;
      history.put("assignments",db.queryForObject("SELECT COUNT(*) FROM gcw_posts WHERE course_id=? AND kind='assignment'",Long.class,cid));
      history.put("learningRecords",db.queryForObject("SELECT COUNT(*) FROM gcw_learning_progress WHERE course_id=?",Long.class,cid));
    }else if("localAsset".equals(kind)){
      var a=localAsset(id);source="UPLOAD";asset=id;title=Maps.text(a.get("original_name"));stamp=a.toString();deleted="DELETED".equals(a.get("status"));
    }else{
      var a="task".equals(kind)?task(id):vod(id);source="VOD";asset=Maps.text(a.get("id"));title=Maps.text(a.get("name"));
      // Transfer progress is deliberately excluded: it must not invalidate a confirmation every second.
      stamp=List.of(a.get("id"),a.get("state"),a.get("name"),Maps.text(a.get("hidden_at"))).toString();
      boolean videoDeleted="DELETED".equals(a.get("state"));
      deleted="task".equals(kind)?a.get("hidden_at")!=null:videoDeleted;
      removeTaskOnly="task".equals(kind)&&videoDeleted;
    }
    var refs=references(source,asset,excluded);long qa=qaReferences(source,asset);boolean managed=Set.of("VOD","UPLOAD").contains(source)&&!asset.isBlank();
    String outcome=removeTaskOnly?"REMOVE_TASK":!managed?"NO_VIDEO":refs.isEmpty()&&qa==0?"DELETE_VIDEO":"KEEP_VIDEO";
    String digest=MediaDigests.text(kind+":"+id+":"+stamp+":"+refs+":"+qa);
    return Maps.map("kind","localAsset".equals(kind)?"asset":kind,"id",id,"title",title,"sourceType",source,"assetId",asset,"courses",Maps.jsonList(refs),"otherReferences",qa,"history",history,"outcome",outcome,"deleted",deleted,"version",digest,"canDelete",!Set.of("asset","localAsset").contains(kind)||refs.isEmpty()&&qa==0);
  }
  public Map<String,Object> preview(String kind,String id){member.requirePermission("manage_courses");return tx.execute(s->{uploads.lockControl();return impact(kind,id);});}
  public Map<String,Object> delete(String kind,String id,String version){
    member.requirePermission("manage_courses");
    return tx.execute(s->{
      uploads.lockControl();var p=impact(kind,id);
      if(Boolean.TRUE.equals(p.get("deleted")))return Maps.map("ok",true,"cleanupState","UNCHANGED");
      if(!"course".equals(kind)&&!"REMOVE_TASK".equals(p.get("outcome"))){
        var pending=db.queryForList("SELECT state FROM gcw_media_deletions WHERE resource_type=? AND resource_id=?",p.get("sourceType"),p.get("assetId"));
        if(!pending.isEmpty())return Maps.map("ok",true,"cleanupState",pending.getFirst().get("state"),"outcome","DELETE_VIDEO");
      }
      if(version==null||!version.equals(p.get("version")))throw changed();
      if(Boolean.FALSE.equals(p.get("canDelete")))throw new ApiException(409,"media_in_use","视频仍有关联课程或答疑回放，请先解除关联。");
      if("course".equals(kind))db.update("UPDATE gcw_courses SET deleted_at=NOW(3),deleted_by=?,published=0,updated_at=NOW(3) WHERE id=? AND deleted_at IS NULL",CourseMedia.owner(),Long.parseLong(id));
      String cleanup="NONE";
      if("DELETE_VIDEO".equals(p.get("outcome"))){enqueue(Maps.text(p.get("sourceType")),Maps.text(p.get("assetId")));cleanup="PENDING";}
      else if("task".equals(kind))db.update("UPDATE gcw_video_imports SET hidden_at=NOW(3),updated_at=NOW(3) WHERE id=?",id);
      var actor=SecurityUtils.current();audit.log(actor.id(),actor.displayName(),"delete_"+kind,"content",id,Maps.map("outcome",p.get("outcome"),"assetId",p.get("assetId")));
      return Maps.map("ok",true,"cleanupState",cleanup,"outcome",p.get("outcome"));
    });
  }
  private void enqueue(String type,String id){
    if(!references(type,id,null).isEmpty()||qaReferences(type,id)>0)throw changed();
    boolean cloudDeleted=false;
    if("VOD".equals(type)){
      var a=vod(id);
      cloudDeleted="CLOUD_DELETED".equals(a.get("state"));
      // Keep the released source key of a cloud-deleted resource; a replacement may already exist.
      db.update("UPDATE gcw_vod_assets SET state=IF(state='CLOUD_DELETED',state,'DELETING'),check_version=check_version+1,next_check_at=NULL,updated_at=NOW(3) WHERE id=?",id);
      // Keep lease deadlines as a barrier for already-running writers, but revoke their tokens.
      db.update("UPDATE gcw_video_imports SET state='DELETING',resume_state=NULL,version=version+1,lease_token=NULL,hidden_at=NULL,updated_at=NOW(3) WHERE asset_id=?",id);
      db.update("UPDATE gcw_media_uploads u JOIN gcw_video_imports i ON i.local_upload_id=u.id SET u.state='CANCELLED',u.lease_token=NULL,u.updated_at=NOW(3) WHERE i.asset_id=?",id);
    }else db.update("UPDATE gcw_media_assets SET status='DELETING' WHERE id=?",id);
    db.update("INSERT INTO gcw_media_deletions(id,resource_type,resource_id,environment,requested_by,cloud_deleted) VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE state=IF(state='DONE',state,'PENDING'),next_attempt_at=NOW(3),error_message=NULL",UUID.randomUUID().toString(),type,id,props.environment(),CourseMedia.owner(),cloudDeleted?1:0);
  }
  public Map<String,Object> retry(String id){
    member.requirePermission("manage_courses");
    return tx.execute(s->{
      uploads.lockControl();
      var rows=db.queryForList("SELECT * FROM gcw_media_deletions WHERE id=? AND environment=?",MediaUploads.id(id),props.environment());
      if(rows.isEmpty())throw missing();var d=rows.getFirst();String type=Maps.text(d.get("resource_type")),resource=Maps.text(d.get("resource_id"));
      if(!deletionStateValid(d)||!references(type,resource,null).isEmpty()||qaReferences(type,resource)>0)throw changed();
      if("VOD".equals(type))environment.configured();
      db.update("UPDATE gcw_media_deletions SET state=IF(state='DONE',state,'PENDING'),next_attempt_at=NOW(3),error_message=NULL WHERE id=?",id);
      return Maps.map("ok",true);
    });
  }
  public List<Map<String,Object>> cleanupList(){member.requirePermission("manage_courses");return Maps.jsonList(db.queryForList("SELECT d.id,d.resource_id AS resourceId,d.resource_type AS sourceType,COALESCE(v.name,m.original_name) AS name,d.state,i.transcript_state AS transcriptState,d.error_message AS errorMessage,d.updated_at AS updatedAt FROM gcw_media_deletions d LEFT JOIN gcw_vod_assets v ON d.resource_type='VOD' AND v.id=d.resource_id LEFT JOIN gcw_video_imports i ON i.asset_id=v.id LEFT JOIN gcw_media_assets m ON d.resource_type='UPLOAD' AND m.id=d.resource_id WHERE d.environment=? ORDER BY (d.state='DONE'),d.updated_at DESC LIMIT 100",props.environment()));}
  @Scheduled(fixedDelay=5000) public void tick(){
    if(!busy.compareAndSet(false,true))return;
    try{executor.execute(()->{try{runOnce();}finally{busy.set(false);}});}catch(RejectedExecutionException e){busy.set(false);}
  }
  @PreDestroy public void close(){executor.shutdownNow();}
  public void runOnce(){
    try(var staging=mutex.acquire("media-staging-cleanup",0)){
      uploads.available();
      var rows=db.queryForList("SELECT * FROM gcw_media_deletions WHERE environment=? AND state IN ('PENDING','RETRY') AND next_attempt_at<=NOW(3) ORDER BY next_attempt_at LIMIT 20",props.environment());
      for(var d:rows){
        try{
          String type=Maps.text(d.get("resource_type")),id=Maps.text(d.get("resource_id"));
          tx.executeWithoutResult(s->{uploads.lockControl();if(!deletionStateValid(d)||!references(type,id,null).isEmpty()||qaReferences(type,id)>0)throw new IllegalStateException("Resource is not eligible for deletion");});
          if("VOD".equals(type)){
            try(var importing=mutex.acquire("vod-worker",0)){
              if(!deleteVod(d,()->{staging.check();importing.check();uploads.available();}))continue;
            }
          }else deleteLocal(id,()->{staging.check();uploads.available();});
          staging.check();
          tx.executeWithoutResult(s->{uploads.lockControl();db.update("UPDATE gcw_media_deletions SET state='DONE',error_message=NULL,updated_at=NOW(3) WHERE id=? AND state IN ('PENDING','RETRY')",d.get("id"));});
        }catch(Exception e){
          if(e instanceof ApiException api&&"media_busy".equals(api.getErrorCode())){
            db.update("UPDATE gcw_media_deletions SET next_attempt_at=TIMESTAMPADD(SECOND,5,NOW(3)) WHERE id=? AND state IN ('PENDING','RETRY')",d.get("id"));continue;
          }
          int attempts=Maps.integer(d.get("attempts"),0)+1;int delay=(int)Math.min(300,5L<<Math.min(6,attempts-1));
          db.update("UPDATE gcw_media_deletions SET state='RETRY',attempts=?,next_attempt_at=TIMESTAMPADD(SECOND,?,NOW(3)),error_message='视频清理尚未完成，请稍后重试。',updated_at=NOW(3) WHERE id=? AND state IN ('PENDING','RETRY')",attempts,delay,d.get("id"));
          log.warn("media_delete_retry deletionId={} errorType={}",d.get("id"),e.getClass().getSimpleName());
        }
      }
    }catch(ApiException ignored){}
    catch(Exception e){log.warn("media_delete_unavailable errorType={}",e.getClass().getSimpleName());}
  }
  private boolean deleteVod(Map<String,Object> deletion,Runnable barrier)throws Exception{
    var a=vod(Maps.text(deletion.get("resource_id")));environment.configured();
    String id=Maps.text(a.get("id")),job=Maps.text(a.get("import_id"));
    var i=db.queryForMap("SELECT * FROM gcw_video_imports WHERE id=?",job);
    if(db.queryForObject("SELECT COUNT(*) FROM gcw_media_uploads u JOIN gcw_video_imports i ON i.local_upload_id=u.id WHERE i.id=? AND (u.lease_until>NOW(3) OR EXISTS(SELECT 1 FROM gcw_media_writes w WHERE w.session_id=u.id AND w.lease_until>NOW(3)))",Long.class,job)>0){
      db.update("UPDATE gcw_media_deletions SET next_attempt_at=TIMESTAMPADD(SECOND,5,NOW(3)) WHERE id=?",deletion.get("id"));return false;
    }
    if(!Maps.flag(deletion.get("cloud_deleted"))){
    var info=cloud.info(Maps.text(a.get("video_id")),Maps.text(a.get("reference_id")));
    if(info==null||info.isNull()||info.isObject()&&info.isEmpty())throw new IllegalStateException("Invalid cloud response");
    if(!info.isMissingNode()){
      if(!props.appId().equals(info.path("AppId").asText())||!Maps.text(a.get("category_id")).equals(info.path("CateId").asText())||!Maps.text(a.get("reference_id")).equals(info.path("ReferenceId").asText())||info.path("VideoId").asText().isBlank())throw new IllegalStateException("Cloud ownership mismatch");
      String video=info.path("VideoId").asText();
      barrier.run();db.update("UPDATE gcw_vod_assets SET video_id=? WHERE id=?",video,id);cloud.delete(video);
      db.update("UPDATE gcw_media_deletions SET next_attempt_at=TIMESTAMPADD(SECOND,5,NOW(3)) WHERE id=?",deletion.get("id"));return false;
    }else if(Maps.text(a.get("video_id")).isBlank()&&Maps.integer(deletion.get("absence_checks"),0)==0){
      db.update("UPDATE gcw_media_deletions SET absence_checks=1,next_attempt_at=TIMESTAMPADD(SECOND,30,NOW(3)) WHERE id=?",deletion.get("id"));return false;
    }
    db.update("UPDATE gcw_media_deletions SET cloud_deleted=1 WHERE id=?",deletion.get("id"));
    }
    barrier.run();var disk=locations.local(Maps.text(i.get("storage_location_id")));disk.checkVolume(true);
    Files.deleteIfExists(disk.resolve("staging/vod/"+props.environment()+"/"+job+".mp4"));
    if(i.get("local_upload_id")!=null){
      String session=MediaUploads.id(Maps.text(i.get("local_upload_id")));
      MediaJobs.removeTree(disk.resolve("staging/uploads/"+session));MediaJobs.removeTree(disk.resolve("staging/assembly/"+session));
    }
    barrier.run();tx.executeWithoutResult(s->{
      uploads.lockControl();environment.check();
      db.update("UPDATE gcw_vod_assets SET state='DELETED',updated_at=NOW(3) WHERE id=?",id);
      db.update("DELETE FROM gcw_vod_parts WHERE import_id=?",job);
      if(i.get("local_upload_id")!=null){db.update("DELETE FROM gcw_media_writes WHERE session_id=?",i.get("local_upload_id"));db.update("UPDATE gcw_media_uploads SET reserved_bytes=0,assembly_bytes=0,cleanup_state='DONE',lease_until=NULL WHERE id=?",i.get("local_upload_id"));}
      db.update("UPDATE gcw_video_imports SET state='CANCELLED',hidden_at=NOW(3),cleaned_at=NOW(3),reserved_bytes=0,lease_until=NULL WHERE id=?",job);
    });return true;
  }
  private void deleteLocal(String id,Runnable barrier)throws Exception{
    var a=db.queryForMap("SELECT file_id FROM gcw_media_assets WHERE id=?",id);
    var sessions=db.queryForList("SELECT id,storage_location_id FROM gcw_media_uploads WHERE asset_id=?",id);
    if(db.queryForObject("SELECT COUNT(*) FROM gcw_media_uploads u WHERE u.asset_id=? AND (u.lease_until>NOW(3) OR EXISTS(SELECT 1 FROM gcw_media_writes w WHERE w.session_id=u.id AND w.lease_until>NOW(3)))",Long.class,id)>0)throw new ApiException(409,"media_busy","视频写入尚未结束。");
    var blobs=db.queryForList("SELECT DISTINCT b.* FROM gcw_file_blobs b WHERE b.id IN (SELECT blob_id FROM gcw_files WHERE id=? UNION SELECT blob_id FROM gcw_media_variants WHERE asset_id=?)",a.get("file_id"),id);
    for(var b:blobs){
      try(var lock=mutex.acquire("blob:"+b.get("sha256"),30)){
        tx.executeWithoutResult(s->{uploads.lockControl();if(!references("UPLOAD",id,null).isEmpty()||qaReferences("UPLOAD",id)>0)throw changed();db.update("UPDATE gcw_files SET deleted_at=NOW(3) WHERE id=?",a.get("file_id"));});
        long refs=db.queryForObject("SELECT (SELECT COUNT(*) FROM gcw_files WHERE blob_id=? AND deleted_at IS NULL)+(SELECT COUNT(*) FROM gcw_media_variants v JOIN gcw_media_assets a ON a.id=v.asset_id WHERE v.blob_id=? AND a.id<>? AND a.status<>'DELETED')",Long.class,b.get("id"),b.get("id"),id);
        barrier.run();lock.check();
        if(refs==0){var disk=locations.local(Maps.text(b.get("storage_location_id")));disk.checkVolume(true);Files.deleteIfExists(disk.resolve(Maps.text(b.get("storage_path"))));}
      }
    }
    for(var session:sessions){barrier.run();var disk=locations.local(Maps.text(session.get("storage_location_id")));disk.checkVolume(true);String upload=MediaUploads.id(Maps.text(session.get("id")));MediaJobs.removeTree(disk.resolve("staging/uploads/"+upload));MediaJobs.removeTree(disk.resolve("staging/assembly/"+upload));}
    barrier.run();tx.executeWithoutResult(s->{uploads.lockControl();db.update("UPDATE gcw_files SET deleted_at=COALESCE(deleted_at,NOW(3)) WHERE id=?",a.get("file_id"));db.update("UPDATE gcw_media_uploads SET state='CANCELLED',reserved_bytes=0,assembly_bytes=0,cleanup_state='DONE',lease_token=NULL,lease_until=NULL WHERE asset_id=?",id);db.update("DELETE FROM gcw_media_grants WHERE asset_id=?",id);db.update("UPDATE gcw_media_assets SET status='DELETED' WHERE id=?",id);});
  }
  private boolean deletionStateValid(Map<String,Object> d){
    String type=Maps.text(d.get("resource_type"));
    if(!Set.of("VOD","UPLOAD").contains(type))return false;
    var rows=db.queryForList("SELECT "+("VOD".equals(type)?"state FROM gcw_vod_assets":"status AS state FROM gcw_media_assets")+" WHERE id=?",d.get("resource_id"));
    if(rows.size()!=1)return false;String state=Maps.text(rows.getFirst().get("state"));
    return "DONE".equals(d.get("state"))?"DELETED".equals(state):Set.of("DELETING","DELETED").contains(state)||"VOD".equals(type)&&"CLOUD_DELETED".equals(state);
  }
  public void validateRestored(){
    for(var d:db.queryForList("SELECT * FROM gcw_media_deletions")){
      String type=Maps.text(d.get("resource_type")),id=Maps.text(d.get("resource_id"));
      if(!Set.of("VOD","UPLOAD").contains(type)||!Set.of("PENDING","RETRY","PAUSED","DONE").contains(Maps.text(d.get("state")))||!props.environment().equals(d.get("environment")))throw ApiException.badRequest("media_backup_invalid","视频清理记录的归属或状态无效。");
      if(!deletionStateValid(d)||!"DONE".equals(d.get("state"))&&(!references(type,id,null).isEmpty()||qaReferences(type,id)>0))throw ApiException.badRequest("media_backup_invalid","视频清理记录仍有业务引用、状态不一致或缺少资源。");
    }
  }
}
