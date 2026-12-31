package com.growthclub.media;

import com.growthclub.common.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.*;
import java.util.UUID;

@Service
public class MediaRestoreGuard {
  private final JdbcTemplate jdbc;
  private final DatabaseMutex mutex;
  private final TransactionTemplate tx;
  public MediaRestoreGuard(JdbcTemplate jdbc,DatabaseMutex mutex,PlatformTransactionManager manager){
    this.jdbc=jdbc;this.mutex=mutex;tx=new TransactionTemplate(manager);tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }
  public void begin(){
    String token=UUID.randomUUID().toString();
    DatabaseMutex.Lock lock=mutex.acquire("media-restore",0);
    DatabaseMutex.Lock cleanup;
    try { cleanup=mutex.acquire("media-staging-cleanup",20); }
    catch(RuntimeException e){lock.close();throw e;}
    DatabaseMutex.Lock verifier=null;
    try{
      tx.executeWithoutResult(status->jdbc.update("UPDATE gcw_media_control SET paused=1,restore_token=?,updated_at=NOW(3) WHERE id=1",token));
      verifier=mutex.acquire("vod-availability",20);
      long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(20);
      while(jdbc.queryForObject("SELECT (SELECT COUNT(*) FROM gcw_media_writes WHERE lease_until>NOW(3))+(SELECT COUNT(*) FROM gcw_media_uploads WHERE state='PROCESSING' AND lease_until>NOW(3))+(SELECT COUNT(*) FROM gcw_video_imports WHERE lease_until>NOW(3))",Integer.class)>0){
        if(System.nanoTime()>deadline)throw new ApiException(409,"media_busy","上传或合并仍在结束中，请暂停上传后重新恢复备份。");
        Thread.sleep(200);
      }
      if(!TransactionSynchronizationManager.isSynchronizationActive())throw new IllegalStateException("Restore requires a transaction");
      var verification=verifier;
      TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
        @Override public void afterCompletion(int status){try{MediaRestoreGuard.this.resume(token);}finally{verification.close();cleanup.close();lock.close();}}
      });
    }catch(InterruptedException e){Thread.currentThread().interrupt();resume(token);if(verifier!=null)verifier.close();cleanup.close();lock.close();throw new IllegalStateException("Restore interrupted",e);}
    catch(RuntimeException e){resume(token);if(verifier!=null)verifier.close();cleanup.close();lock.close();throw e;}
  }
  private void resume(String token){tx.executeWithoutResult(status->jdbc.update("UPDATE gcw_media_control SET paused=0,restore_token=NULL,updated_at=NOW(3) WHERE id=1 AND restore_token=?",token));}
  @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
  public void recover(){
    // A database lock disappears with the dead process; a live restore keeps this claim unavailable.
    try(var lock=mutex.acquire("media-restore",0)){jdbc.update("UPDATE gcw_media_control SET paused=0,restore_token=NULL,updated_at=NOW(3) WHERE id=1");}
    catch(ApiException ignored){}
  }
  public void invalidateRestoredSessions(){
    jdbc.update("UPDATE gcw_media_deletions SET state='PAUSED',error_message='备份恢复后视频清理已暂停，请核对数据后重新确认删除。' WHERE state<>'DONE'");
    jdbc.update("DELETE FROM gcw_media_grants");jdbc.update("DELETE FROM gcw_media_writes");
    jdbc.update("UPDATE gcw_media_uploads SET state='INVALIDATED',reserved_bytes=0,lease_token=NULL,lease_until=NULL,cleanup_state='PENDING',cleanup_token=NULL,cleanup_until=NULL,error_code='backup_restored',error_message='备份恢复后原活动任务已作废，请重新上传。' WHERE state IN ('UPLOADING','QUEUED','PROCESSING')");
    jdbc.update("UPDATE gcw_video_imports SET resume_state=state,state='PAUSED',lease_token=NULL,lease_until=NULL,version=version+1,error_code='backup_restored',error_message='备份恢复后任务已暂停，请核对环境与中转文件后继续。' WHERE state IN ('WAITING_UPLOAD','ASSEMBLING','QUEUED','DOWNLOADING','UPLOADING','TRANSCODING')");
    jdbc.update("UPDATE gcw_video_imports i JOIN gcw_media_uploads u ON u.id=i.local_upload_id SET i.state='FAILED',i.resume_state=NULL,i.error_code='backup_restored',i.error_message='备份恢复后原本地上传已作废，请重新上传。' WHERE u.state='INVALIDATED' AND i.state='PAUSED'");
    jdbc.update("UPDATE gcw_vod_assets a JOIN gcw_video_imports i ON i.asset_id=a.id SET a.state='FAILED' WHERE i.error_code='backup_restored' AND i.state='FAILED' AND a.state='IMPORTING'");
    jdbc.update("UPDATE gcw_video_imports SET lease_token=NULL,lease_until=NULL");
    jdbc.update("UPDATE gcw_vod_environment SET operations_paused=1");
  }
}
