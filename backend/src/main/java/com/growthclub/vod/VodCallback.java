package com.growthclub.vod;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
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
  public VodCallback(VodProperties props,VodEnvironment environment,JdbcTemplate jdbc,ObjectMapper json){this.props=props;this.environment=environment;this.jdbc=jdbc;this.json=json;}
  static String digest(String type,String text){try{return HexFormat.of().formatHex(MessageDigest.getInstance(type).digest(text.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
  static boolean authentic(String url,String key,String timestamp,String signature,long now){
    if(url.isBlank()||key.isBlank()||timestamp==null||!timestamp.matches("[0-9]{10}")||signature==null||!signature.matches("[a-fA-F0-9]{32}"))return false;
    if(Math.abs(now-Long.parseLong(timestamp))>300)return false;
    return MessageDigest.isEqual(digest("MD5",url+"|"+timestamp+"|"+key).getBytes(StandardCharsets.US_ASCII),signature.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
  }
  @PostMapping("/vod/callback") public Map<String,Object> receive(HttpServletRequest request)throws java.io.IOException{
    environment.check();
    if(!authentic(props.callbackUrl(),props.callbackKey(),request.getHeader("X-VOD-TIMESTAMP"),request.getHeader("X-VOD-SIGNATURE"),Instant.now().getEpochSecond()))throw ApiException.unauthorized("vod_callback_invalid","回调认证失败。");
    byte[] body=request.getInputStream().readNBytes(65537);if(body.length>65536)throw new ApiException(413,"vod_callback_large","回调内容过大。");
    var event=json.readTree(body);String video=event.path("VideoId").asText(),type=event.path("EventType").asText();
    if(video.length()>64||type.length()>80)throw ApiException.badRequest("vod_callback_invalid","回调字段无效。");
    var rows=jdbc.queryForList("SELECT id FROM gcw_vod_assets WHERE video_id=? AND environment=? AND app_id=?",video,props.environment(),props.appId());
    if(rows.isEmpty())return Map.of("ok",true);
    String key=digest("SHA-256",props.environment()+":"+new String(body,StandardCharsets.UTF_8));
    int inserted=jdbc.update("INSERT IGNORE INTO gcw_vod_events(event_key,video_id,event_type,environment) VALUES(?,?,?,?)",key,video,type,props.environment());
    if(inserted>0)jdbc.update("UPDATE gcw_video_imports SET next_attempt_at=NOW(3) WHERE asset_id=? AND environment=? AND state='TRANSCODING'",rows.getFirst().get("id"),props.environment());
    return Map.of("ok",true);
  }
}
