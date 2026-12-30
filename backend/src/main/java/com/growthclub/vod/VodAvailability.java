package com.growthclub.vod;

import com.fasterxml.jackson.databind.JsonNode;
import com.growthclub.common.*;
import com.growthclub.media.DatabaseMutex;
import jakarta.annotation.PreDestroy;
import org.slf4j.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class VodAvailability {
  private static final Logger log=LoggerFactory.getLogger(VodAvailability.class);
  private final JdbcTemplate jdbc;
  private final VodProperties props;
  private final VodEnvironment environment;
  private final VodCloud cloud;
  private final MediaDownload download;
  private final DatabaseMutex mutex;
  private final TransactionTemplate tx;
  private final AtomicBoolean busy=new AtomicBoolean();
  private final ExecutorService executor=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("vod-availability").factory());
  public VodAvailability(JdbcTemplate jdbc,VodProperties props,VodEnvironment environment,VodCloud cloud,MediaDownload download,DatabaseMutex mutex,PlatformTransactionManager manager){
    this.jdbc=jdbc;this.props=props;this.environment=environment;this.cloud=cloud;this.download=download;this.mutex=mutex;tx=new TransactionTemplate(manager);
  }
  @PreDestroy public void close(){executor.shutdownNow();}
  @Scheduled(fixedDelay=5000) public void tick(){
    if(!props.enabled()||!props.workerEnabled()||!busy.compareAndSet(false,true))return;
    try{executor.execute(()->{try{runOnce();}finally{busy.set(false);}});}catch(RejectedExecutionException error){busy.set(false);}
  }
  static void verifyCloud(VodProperties props,Map<String,Object> asset,JsonNode info){
    if(!props.appId().equals(info.path("AppId").asText())||!Maps.text(asset.get("reference_id")).equals(info.path("ReferenceId").asText())
        ||!Maps.text(asset.get("category_id")).equals(info.path("CateId").asText()))
      throw VodErrors.unavailable("vod_cloud_mismatch","云端视频归属与当前资源不一致，已阻止访问。");
  }
  static boolean absent(JsonNode info){return info!=null&&info.isMissingNode();}
  static boolean playable(VodCloud.Variant variant){return Set.of("mp4","m3u8").contains(variant.format());}
  static void requireAvailable(Map<String,Object> asset){
    String state=Maps.text(asset.get("state"));
    if(!state.equals("READY"))throw new ApiException(state.equals("CLOUD_DELETED")?410:503,"vod_video_unavailable","视频暂不可用，请联系团队更换视频。");
  }
  // Callers hold the media-control and asset locks in this order.
  void markDeletedLocked(Map<String,Object> asset){
    jdbc.update("UPDATE gcw_vod_assets SET state='CLOUD_DELETED',unavailable_reason='云端视频已删除，请重新导入并替换课程视频。',cloud_checked_at=NOW(3),next_check_at=NULL,check_version=check_version+1,updated_at=NOW(3) WHERE id=? AND environment=? AND state NOT IN ('DELETED','DELETING','CLOUD_DELETED')",asset.get("id"),props.environment());
    jdbc.update("UPDATE gcw_video_imports SET error_code=IF(state IN ('READY','CANCELLED'),error_code,'vod_video_unavailable'),error_message=IF(state IN ('READY','CANCELLED'),error_message,'云端视频已删除，请重新导入。'),state=IF(state IN ('READY','CANCELLED'),state,'FAILED'),resume_state=NULL,lease_token=NULL,lease_until=NULL,version=version+1,updated_at=NOW(3) WHERE asset_id=? AND environment=?",asset.get("id"),props.environment());
  }
  void scheduleLocked(Map<String,Object> asset){
    jdbc.update("UPDATE gcw_vod_assets SET next_check_at=NOW(3),check_version=check_version+1 WHERE id=? AND environment=? AND state IN ('READY','UNAVAILABLE')",asset.get("id"),props.environment());
  }
  void requestCheck(Map<String,Object> asset){
    tx.executeWithoutResult(status->{
      lockControl();environment.check();
      if(jdbc.queryForObject("SELECT operations_paused FROM gcw_vod_environment WHERE id=1",Integer.class)!=0)return;
      scheduleLocked(asset);
    });
  }
  private void lockControl(){jdbc.queryForMap("SELECT paused FROM gcw_media_control WHERE id=1 FOR UPDATE");}
  public void runOnce(){
    try(var lock=mutex.acquire("vod-availability",0)){
      environment.configured();
      var rows=jdbc.queryForList("SELECT a.*,i.reference_id FROM gcw_vod_assets a JOIN gcw_video_imports i ON i.asset_id=a.id WHERE a.environment=? AND a.app_id=? AND a.state IN ('READY','UNAVAILABLE') AND (a.next_check_at IS NULL OR a.next_check_at<=NOW(3)) ORDER BY a.next_check_at,a.id LIMIT 20",props.environment(),props.appId());
      for(var asset:rows){
        if(Thread.currentThread().isInterrupted())return;environment.configured();lock.check();
        try{check(asset);}catch(Exception error){
          postpone(asset);log.warn("vod_availability_failed assetId={} errorType={}",asset.get("id"),error.getClass().getSimpleName());
        }
      }
    }catch(ApiException ignored){/* Maintenance, restoration, or another verifier owns the batch. */}
    catch(Exception error){log.warn("vod_availability_unavailable errorType={}",error.getClass().getSimpleName());}
  }
  private void check(Map<String,Object> asset)throws Exception{
    String videoId=Maps.text(asset.get("video_id"));var info=cloud.info(videoId,null);
    boolean missing=absent(info);String reason=null;
    if(!missing){
      verifyCloud(props,asset,info);
      boolean playable=false;
      if("Normal".equals(info.path("Status").asText())){
        var variants=cloud.playback(videoId);
        Exception probeError=null;
        for(var variant:variants)if(playable(variant)){
          try{download.probe(variant.url());playable=true;break;}catch(Exception error){probeError=error;}
        }
        if(!playable&&probeError!=null)throw probeError;
      }
      if(!playable)reason="云端暂无可播放的 MP4 / HLS 输出，请检查或更换视频。";
    }
    String unavailable=reason;
    tx.executeWithoutResult(status->{
      lockControl();environment.configured();var current=lockedSnapshot(asset);if(current==null)return;
      if(missing){
        Long elapsed=jdbc.queryForObject("SELECT TIMESTAMPDIFF(SECOND,missing_since,NOW(3)) FROM gcw_vod_assets WHERE id=?",Long.class,asset.get("id"));
        if(elapsed!=null&&elapsed>=30){markDeletedLocked(current);return;}
        jdbc.update("UPDATE gcw_vod_assets SET missing_since=COALESCE(missing_since,NOW(3)),cloud_checked_at=NOW(3),next_check_at=TIMESTAMPADD(SECOND,30,NOW(3)),check_version=check_version+1 WHERE id=?",asset.get("id"));
      }else{
        jdbc.update("UPDATE gcw_vod_assets SET state=?,unavailable_reason=?,missing_since=NULL,cloud_checked_at=NOW(3),next_check_at=TIMESTAMPADD(SECOND,300,NOW(3)),check_version=check_version+1,updated_at=NOW(3) WHERE id=?",unavailable==null?"READY":"UNAVAILABLE",unavailable,asset.get("id"));
      }
    });
  }
  private Map<String,Object> lockedSnapshot(Map<String,Object> asset){
    var rows=jdbc.queryForList("SELECT * FROM gcw_vod_assets WHERE id=? AND environment=? AND app_id=? FOR UPDATE",asset.get("id"),props.environment(),props.appId());
    if(rows.isEmpty())return null;var current=rows.getFirst();
    if(!Set.of("READY","UNAVAILABLE").contains(current.get("state"))||!Objects.equals(current.get("video_id"),asset.get("video_id"))
        ||Maps.integer(current.get("check_version"),0)!=Maps.integer(asset.get("check_version"),0))return null;
    return current;
  }
  private void postpone(Map<String,Object> asset){
    tx.executeWithoutResult(status->{
      lockControl();environment.configured();if(lockedSnapshot(asset)==null)return;
      jdbc.update("UPDATE gcw_vod_assets SET next_check_at=TIMESTAMPADD(SECOND,300,NOW(3)),check_version=check_version+1 WHERE id=?",asset.get("id"));
    });
  }
}
