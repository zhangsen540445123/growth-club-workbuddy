package com.growthclub.media;

import com.growthclub.common.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

@Service
public class MediaUploads implements MediaUploadCoordinator {
  private static final Logger log=LoggerFactory.getLogger(MediaUploads.class);
  private final JdbcTemplate jdbc;
  private final MediaProperties props;
  private final StorageLocations locations;
  private final DatabaseMutex mutex;
  private final TransactionTemplate tx;
  private final TransactionTemplate createTx;
  public MediaUploads(JdbcTemplate jdbc,MediaProperties props,StorageLocations locations,DatabaseMutex mutex,PlatformTransactionManager manager) {
    this.jdbc=jdbc;this.props=props;this.locations=locations;this.mutex=mutex;
    tx=new TransactionTemplate(manager);tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    createTx=new TransactionTemplate(manager);
  }
  public void enabled() { if(!props.isEnabled())throw new ApiException(503,"media_disabled","视频上传尚未启用。"); }
  public void available() {
    if(jdbc.queryForObject("SELECT paused FROM gcw_media_control WHERE id=1",Integer.class)!=0)
      throw new ApiException(503,"media_maintenance","数据恢复期间暂停视频操作，请稍后重试。");
  }
  public void lockControl() {
    if(((Number)jdbc.queryForMap("SELECT paused FROM gcw_media_control WHERE id=1 FOR UPDATE").get("paused")).intValue()!=0)
      throw new ApiException(503,"media_maintenance","数据恢复期间暂停视频操作，请稍后重试。");
  }
  static String id(String value) {
    try { if(!UUID.fromString(value).toString().equals(value))throw new IllegalArgumentException();return value; }
    catch(Exception e){throw ApiException.notFound("not_found","上传任务不存在。");}
  }
  static long number(Map<String,Object> row,String key) {return ((Number)row.get(key)).longValue();}
  Map<String,Object> row(String session,boolean lock) {
    var rows=jdbc.queryForList("SELECT u.*,DATE_FORMAT(TIMESTAMPADD(MICROSECOND,TIMESTAMPDIFF(MICROSECOND,NOW(3),expires_at),UTC_TIMESTAMP(3)), '%Y-%m-%dT%H:%i:%s.%fZ') AS expires_at_utc FROM gcw_media_uploads u WHERE id=?"+(lock?" FOR UPDATE":""),id(session));
    if(rows.isEmpty())throw ApiException.notFound("not_found","上传任务不存在。");return rows.getFirst();
  }
  private Map<String,Object> owned(String session,String owner,boolean lock) {
    var row=row(session,lock);if(!owner.equals(row.get("owner_id")))throw ApiException.notFound("not_found","上传任务不存在。");return row;
  }
  private void uploading(Map<String,Object> row) {
    if(!"UPLOADING".equals(row.get("state"))||!"PENDING".equals(row.get("cleanup_state")))throw conflict("任务当前不能接收分片，请刷新状态。");
    if("VOD_IMPORT".equals(row.get("purpose")) && jdbc.queryForObject("SELECT COUNT(*) FROM gcw_video_imports i JOIN gcw_vod_assets a ON a.id=i.asset_id JOIN gcw_vod_environment e ON BINARY e.environment=BINARY a.environment AND BINARY e.app_id=BINARY a.app_id WHERE i.local_upload_id=? AND i.state='WAITING_UPLOAD' AND a.state='IMPORTING' AND e.operations_paused=0",Integer.class,row.get("id"))!=1)throw conflict("导入任务已暂停或结束，请刷新状态。");
  }
  public Map<String,Object> create(String owner,Map<String,Object> input) {
    return create(owner,input,"MEDIA_ASSET");
  }
  public Map<String,Object> createVod(String owner,Map<String,Object> input) {
    return create(owner,input,"VOD_IMPORT");
  }
  private Map<String,Object> create(String owner,Map<String,Object> input,String purpose) {
    enabled();
    String name=Maps.text(input.get("name")).trim(),hash=Maps.text(input.get("sha256")).toLowerCase(Locale.ROOT),requestKey=Maps.text(input.get("requestKey"));
    long size;try{size=Long.parseLong(String.valueOf(input.get("size")));}catch(Exception e){throw invalid("文件大小无效。");}
    if(size<=0||size>props.getMaxBytes())throw invalid("文件大小须在 1 字节到 "+props.getMaxBytes()+" 字节之间。");
    if(!hash.matches("[0-9a-f]{64}")||!requestKey.matches("[A-Za-z0-9_-]{16,64}")||name.isBlank()||name.length()>255||!name.toLowerCase(Locale.ROOT).endsWith(".mp4"))throw invalid("请选择 MP4 文件并完成内容校验。");
    long bytes=size;
    String session=createTx.execute(status->{
      lockControl();
      var existing=jdbc.queryForList("SELECT * FROM gcw_media_uploads WHERE owner_id=? AND request_key=?",owner,requestKey);
      if(!existing.isEmpty()){var r=existing.getFirst();if(number(r,"expected_size")!=bytes||!hash.equals(r.get("expected_sha256"))||!purpose.equals(r.get("purpose")))throw conflict("创建请求与原任务文件不一致。");return Maps.text(r.get("id"));}
      String location=props.getDefaultLocation();var disk=locations.local(location);disk.checkVolume(true);
      long reservation=Math.addExact(Math.multiplyExact(bytes,2),Math.multiplyExact((long)props.getChunkBytes(),2));
      checkSpace(location,reservation);
      String value=UUID.randomUUID().toString();
      jdbc.update("INSERT INTO gcw_media_uploads(id,owner_id,request_key,original_name,expected_size,expected_sha256,chunk_size,part_count,storage_location_id,reserved_bytes,expires_at,purpose) VALUES(?,?,?,?,?,?,?,?,?,?,TIMESTAMPADD(SECOND,?,NOW(3)),?)",value,owner,requestKey,name,bytes,hash,props.getChunkBytes(),(bytes-1)/props.getChunkBytes()+1,location,reservation,props.getExpirySeconds(),purpose);
      return value;
    });
    log.info("media_upload_created sessionId={}",session);return get(owner,session);
  }
  public List<Map<String,Object>> list(String owner) {
    return jdbc.queryForList("SELECT id FROM gcw_media_uploads WHERE owner_id=? ORDER BY created_at DESC LIMIT 100",owner).stream().map(r->get(owner,Maps.text(r.get("id")))).toList();
  }
  public Map<String,Object> get(String owner,String session) {
    var r=owned(session,owner,false);
    return Maps.map("id",r.get("id"),"name",r.get("original_name"),"size",r.get("expected_size"),"sha256",r.get("expected_sha256"),
        "chunkBytes",r.get("chunk_size"),"partCount",r.get("part_count"),"state",r.get("state"),"expiresAt",r.get("expires_at_utc"),
        "assetId",r.get("asset_id"),"errorCode",r.get("error_code"),"errorMessage",r.get("error_message"),
        "parts",jdbc.queryForList("SELECT part_index AS partIndex,size_bytes AS size,sha256 FROM gcw_media_parts WHERE session_id=? ORDER BY part_index",session));
  }
  // Preserve the database TTL without interpreting its local DATETIME as UTC.
  static String grantExpiry(JdbcTemplate db, String tokenHash) {
    return db.queryForObject("SELECT DATE_FORMAT(TIMESTAMPADD(MICROSECOND,TIMESTAMPDIFF(MICROSECOND,NOW(3),expires_at),UTC_TIMESTAMP(3)), '%Y-%m-%dT%H:%i:%s.%fZ') FROM gcw_media_grants WHERE token_hash=?", String.class, tokenHash);
  }
  static String instant(Object value) {
    if(value instanceof java.sql.Timestamp time)return time.toInstant().toString();
    if(value instanceof java.time.LocalDateTime time)return time.atZone(java.time.ZoneId.systemDefault()).toInstant().toString();
    return String.valueOf(value);
  }
  public Map<String,Object> put(String owner,String session,int index,long contentLength,String hash,InputStream input) {
    enabled();id(session);
    if(hash==null||!hash.matches("[0-9a-f]{64}"))throw invalid("分片摘要无效。");
    String token=UUID.randomUUID().toString();Path[] temporary={null};
    try(var partLock=mutex.acquire("part:"+session+":"+index,0)) {
      Map<String,Object> r=tx.execute(status->{
        lockControl();var current=owned(session,owner,true);uploading(current);
        if(jdbc.queryForObject("SELECT expires_at<=NOW(3) FROM gcw_media_uploads WHERE id=?",Boolean.class,session))throw new ApiException(410,"media_expired","上传任务已过期，请新建任务。");
        long expected=partLength(current,index);if(contentLength!=expected)throw invalid("分片长度与任务不一致。");
        var existing=jdbc.queryForList("SELECT * FROM gcw_media_parts WHERE session_id=? AND part_index=?",session,index);
        if(!existing.isEmpty()&&(!hash.equals(existing.getFirst().get("sha256"))||number(existing.getFirst(),"size_bytes")!=expected))throw conflict("该分片编号已保存其他内容。");
        jdbc.update("DELETE FROM gcw_media_writes WHERE session_id=? AND lease_until<=NOW(3)",session);
        if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_writes WHERE session_id=?",Integer.class,session)>=2)throw conflict("每个上传任务最多同时上传两个分片。");
        jdbc.update("INSERT INTO gcw_media_writes(session_id,part_index,token,lease_until) VALUES(?,?,?,TIMESTAMPADD(SECOND,120,NOW(3)))",session,index,token);
        return current;
      });
      String location=Maps.text(r.get("storage_location_id"));var disk=locations.local(location);disk.checkVolume(true);checkSpace(location,0);
      Path dir=disk.resolve("staging/uploads/"+session+"/parts");Files.createDirectories(dir);
      Path temp=dir.resolve(index+"."+token+".writing");temporary[0]=temp;
      MessageDigest digest=MediaDigests.sha256();long received=0,tick=System.nanoTime();
      try(var channel=FileChannel.open(temp,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){
        byte[] buffer=new byte[65536];int n;
        while((n=input.read(buffer))!=-1){
          received+=n;if(received>contentLength)throw invalid("分片内容超出声明大小。");digest.update(buffer,0,n);
          ByteBuffer block=ByteBuffer.wrap(buffer,0,n);while(block.hasRemaining())channel.write(block);
          if(System.nanoTime()-tick>1_000_000_000L){writeHeartbeat(session,index,token,location);partLock.check();tick=System.nanoTime();}
        }channel.force(true);
      }
      if(received!=contentLength||!hash.equals(MediaDigests.hex(digest.digest())))throw invalid("分片内容校验失败，请重试。");
      tx.executeWithoutResult(status->{
        lockControl();var current=owned(session,owner,true);uploading(current);
        if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_writes WHERE session_id=? AND part_index=? AND token=? AND lease_until>NOW(3)",Integer.class,session,index,token)!=1)throw conflict("分片写入已失效，请重新查询任务。");
        disk.checkVolume(true);partLock.check();
        try{Files.move(temp,dir.resolve(index+".part"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(IOException e){throw new IllegalStateException("Could not publish part",e);}
        int added=jdbc.update("INSERT IGNORE INTO gcw_media_parts(session_id,part_index,size_bytes,sha256) VALUES(?,?,?,?)",session,index,contentLength,hash);
        if(added==1)jdbc.update("UPDATE gcw_media_uploads SET stored_bytes=stored_bytes+?,expires_at=TIMESTAMPADD(SECOND,?,NOW(3)),updated_at=NOW(3) WHERE id=?",contentLength,props.getExpirySeconds(),session);
        jdbc.update("DELETE FROM gcw_media_writes WHERE session_id=? AND part_index=? AND token=?",session,index,token);
      });
      return Maps.map("ok",true,"partIndex",index);
    } catch(IOException e){throw new ApiException(503,"media_write_failed","分片保存失败，请检查视频存储目录后重试。");}
    finally {
      if(temporary[0]!=null)try{Files.deleteIfExists(temporary[0]);}catch(IOException e){log.warn("media_part_temp_cleanup_failed sessionId={}",session);}
      jdbc.update("DELETE FROM gcw_media_writes WHERE session_id=? AND part_index=? AND token=?",session,index,token);
    }
  }
  private void writeHeartbeat(String session,int index,String token,String location){
    available();locations.local(location).checkVolume(true);checkSpace(location,0);
    uploading(row(session,false));
    if(jdbc.update("UPDATE gcw_media_writes w JOIN gcw_media_uploads u ON u.id=w.session_id SET w.lease_until=TIMESTAMPADD(SECOND,120,NOW(3)) WHERE w.session_id=? AND w.part_index=? AND w.token=? AND w.lease_until>NOW(3) AND u.state='UPLOADING' AND u.cleanup_state='PENDING'",session,index,token)!=1)throw conflict("分片写入已失效，请重试。");
  }
  long partLength(Map<String,Object> row,int index) {
    if(index<0||index>=number(row,"part_count"))throw invalid("分片编号无效。");
    return Math.min(number(row,"chunk_size"),number(row,"expected_size")-index*number(row,"chunk_size"));
  }
  public Map<String,Object> complete(String owner,String session){
    enabled();tx.executeWithoutResult(status->{
      lockControl();var r=owned(session,owner,true);String state=Maps.text(r.get("state"));
      if(Set.of("READY","QUEUED","PROCESSING").contains(state))return;uploading(r);
      if(jdbc.queryForObject("SELECT expires_at<=NOW(3) FROM gcw_media_uploads WHERE id=?",Boolean.class,session))throw new ApiException(410,"media_expired","上传任务已过期。");
      if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_writes WHERE session_id=? AND lease_until>NOW(3)",Integer.class,session)>0)throw conflict("仍有分片正在上传。");
      if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_parts WHERE session_id=?",Long.class,session)!=number(r,"part_count"))throw invalid("文件分片不完整，请继续上传。");
      jdbc.update("UPDATE gcw_media_uploads SET state='QUEUED',updated_at=NOW(3) WHERE id=?",session);
      if("VOD_IMPORT".equals(r.get("purpose")))jdbc.update("UPDATE gcw_video_imports SET state='ASSEMBLING',resume_state='ASSEMBLING',version=version+1,updated_at=NOW(3) WHERE local_upload_id=? AND state='WAITING_UPLOAD'",session);
    });return get(owner,session);
  }
  public Map<String,Object> cancel(String owner,String session){
    tx.executeWithoutResult(status->{
      lockControl();var r=owned(session,owner,true);String state=Maps.text(r.get("state"));
      if("PROCESSING".equals(state))throw conflict("视频正在合并校验，请等待处理结束。");
      if(Set.of("READY","CANCELLED","EXPIRED","INVALIDATED","FAILED").contains(state))return;
      jdbc.update("UPDATE gcw_media_uploads SET state='CANCELLED',reserved_bytes=0,updated_at=NOW(3) WHERE id=?",session);
    });return get(owner,session);
  }
  public void checkSpace(String location,long additional){
    var disk=locations.local(location);disk.checkVolume(true);
    try{
      var store=Files.getFileStore(disk.root());long reserve=Math.max(props.getMinFreeBytes(),(long)Math.ceil(store.getTotalSpace()*props.getMinFreeRatio()));
      Long pending=jdbc.queryForObject("SELECT COALESCE(SUM(GREATEST(0,reserved_bytes-stored_bytes-assembly_bytes)),0) FROM gcw_media_uploads WHERE storage_location_id=? AND state IN ('UPLOADING','QUEUED','PROCESSING','FAILED')",Long.class,location);
      Long imports=jdbc.queryForObject("SELECT COALESCE(SUM(GREATEST(0,reserved_bytes-downloaded_bytes)),0) FROM gcw_video_imports WHERE storage_location_id=? AND cleaned_at IS NULL",Long.class,location);
      if(store.getUsableSpace()-Objects.requireNonNull(pending)-Objects.requireNonNull(imports)-additional<reserve)throw new ApiException(507,"media_disk_full","视频存储空间不足，已暂停上传，请联系管理员。");
    }catch(IOException e){throw new ApiException(503,"media_mount_unavailable","视频存储目录不可用。");}
  }
  static ApiException invalid(String message){return ApiException.badRequest("invalid_media",message);}
  static ApiException conflict(String message){return new ApiException(409,"media_conflict",message);}
}
