package com.growthclub.vod;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;

@RestController
public class VodCallback {
  private final VodProperties props;
  private final VodEnvironment environment;
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;
  private final TransactionTemplate tx;
  private final VodAvailability availability;
  public VodCallback(VodProperties props,VodEnvironment environment,JdbcTemplate jdbc,ObjectMapper json,PlatformTransactionManager manager,VodAvailability availability){
    this.props=props;this.environment=environment;this.jdbc=jdbc;this.json=json;this.tx=new TransactionTemplate(manager);this.availability=availability;
  }
  static String digest(String type,String text){try{return HexFormat.of().formatHex(MessageDigest.getInstance(type).digest(text.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
  static boolean authentic(String url,String key,String timestamp,String signature,long now){
    if(url.isBlank()||key.isBlank()||timestamp==null||!timestamp.matches("[0-9]{10}")||signature==null||!signature.matches("[a-fA-F0-9]{32}"))return false;
    if(Math.abs(now-Long.parseLong(timestamp))>300)return false;
    return MessageDigest.isEqual(digest("MD5",url+"|"+timestamp+"|"+key).getBytes(StandardCharsets.US_ASCII),signature.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
  }
  @PostMapping("/vod/callback") public Map<String,Object> receive(HttpServletRequest request)throws java.io.IOException{
    if(!authentic(props.callbackUrl(),props.callbackKey(),request.getHeader("X-VOD-TIMESTAMP"),request.getHeader("X-VOD-SIGNATURE"),Instant.now().getEpochSecond()))throw ApiException.unauthorized("vod_callback_invalid","回调认证失败。");
    byte[] body=request.getInputStream().readNBytes(65537);if(body.length>65536)throw new ApiException(413,"vod_callback_large","回调内容过大。");
    VodEvent event;
    try(var parser=json.getFactory().createParser(body)){
      parser.enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
      com.fasterxml.jackson.databind.JsonNode node=json.readTree(parser);if(parser.nextToken()!=null)throw VodEvent.invalid();event=VodEvent.parse(node);
    }catch(com.fasterxml.jackson.core.JacksonException error){throw VodEvent.invalid();}
    if(event==null)return Map.of("ok",true);
    String summary=event.json(json),key=digest("SHA-256",props.environment()+":"+summary);
    tx.executeWithoutResult(status->{
      jdbc.queryForMap("SELECT paused FROM gcw_media_control WHERE id=1 FOR UPDATE");environment.configured();
      var rows=jdbc.queryForList("SELECT * FROM gcw_vod_assets WHERE video_id=? AND environment=? AND app_id=? FOR UPDATE",event.videoId(),props.environment(),props.appId());
      if(rows.isEmpty())return;var asset=rows.getFirst();
      int inserted=jdbc.update("INSERT IGNORE INTO gcw_vod_events(event_key,video_id,event_type,environment,event_time,event_status,summary) VALUES(?,?,?,?,?,?,?)",key,event.videoId(),event.type(),props.environment(),event.time(),event.status(),summary);
      if(inserted==0||Set.of("DELETED","CLOUD_DELETED","DELETING").contains(asset.get("state")))return;
      if(event.type().equals("DeleteMediaComplete")&&event.status().equals("success")&&event.deleteType().equals("all")){availability.markDeletedLocked(asset);return;}
      availability.scheduleLocked(asset);
      if(event.type().equals("TranscodeComplete"))jdbc.update("UPDATE gcw_video_imports SET transcode_completed_at=COALESCE(transcode_completed_at,NOW(3)) WHERE asset_id=? AND environment=?",asset.get("id"),props.environment());
      jdbc.update("UPDATE gcw_video_imports SET next_attempt_at=NOW(3) WHERE asset_id=? AND environment=? AND state IN ('UPLOADING','TRANSCODING')",asset.get("id"),props.environment());
    });
    return Map.of("ok",true);
  }
}
