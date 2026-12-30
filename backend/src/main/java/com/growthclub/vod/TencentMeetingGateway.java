package com.growthclub.vod;

import com.fasterxml.jackson.databind.*;
import com.growthclub.common.Maps;
import org.springframework.stereotype.Component;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@Component
public class TencentMeetingGateway implements MeetingGateway {
  private final MeetingProperties props;
  private final ObjectMapper json;
  private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
  public TencentMeetingGateway(MeetingProperties props,ObjectMapper json){this.props=props;this.json=json;}
  static String signature(String key,String secret,String nonce,String timestamp,String uri){
    try{
      String input="GET\nX-TC-Key="+key+"&X-TC-Nonce="+nonce+"&X-TC-Timestamp="+timestamp+"\n"+uri+"\n";
      Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
      return Base64.getEncoder().encodeToString(HexFormat.of().formatHex(mac.doFinal(input.getBytes(StandardCharsets.UTF_8))).getBytes(StandardCharsets.UTF_8));
    }catch(Exception e){throw new IllegalStateException("Meeting signature unavailable");}
  }
  private JsonNode get(String path,Map<String,String> fields){
    if(props.appId().isBlank()||props.sdkId().isBlank()||props.secretId().isBlank()||props.secretKey().isBlank()||props.operatorId().isBlank())
      throw VodErrors.unavailable("meeting_config_missing","请配置腾讯会议应用凭据和操作人 UserID。");
    var params=parameters(path,fields);
    String uri=path+"?"+params.entrySet().stream().map(e->encode(e.getKey())+"="+encode(e.getValue())).collect(java.util.stream.Collectors.joining("&"));
    String timestamp=Long.toString(Instant.now().getEpochSecond()),nonce=Integer.toString(new java.security.SecureRandom().nextInt(Integer.MAX_VALUE));
    var request=HttpRequest.newBuilder(URI.create("https://api.meeting.qq.com"+uri)).timeout(Duration.ofSeconds(30))
        .header("X-TC-Key",props.secretId()).header("X-TC-Timestamp",timestamp).header("X-TC-Nonce",nonce)
        .header("X-TC-Signature",signature(props.secretId(),props.secretKey(),nonce,timestamp,uri))
        .header("AppId",props.appId()).header("SdkId",props.sdkId()).header("X-TC-Registered","1").GET().build();
    try{
      var response=http.send(request,HttpResponse.BodyHandlers.ofInputStream());
      try(var input=response.body()){
        byte[] bytes=input.readNBytes(4*1024*1024+1);
        if(bytes.length>4*1024*1024)throw VodErrors.unavailable("meeting_response_large","腾讯会议返回数据超过限制。");
        JsonNode body=json.readTree(bytes);
        if(response.statusCode()!=200||body.has("error_info"))throw VodErrors.unavailable("meeting_api_failed","腾讯会议接口暂不可用，请检查操作人权限、IP 白名单及应用配置。");
        return body;
      }
    }catch(com.growthclub.common.ApiException e){throw e;}
    catch(InterruptedException e){Thread.currentThread().interrupt();throw VodErrors.unavailable("meeting_interrupted","腾讯会议请求已中断。");}
    catch(Exception e){throw VodErrors.unavailable("meeting_unreachable","暂时无法连接腾讯会议，请稍后重试。");}
  }
  Map<String,String> parameters(String path,Map<String,String> fields){
    var params=new LinkedHashMap<>(fields);
    if("/v1/addresses".equals(path))params.put("userid",props.operatorId());
    else {params.put("operator_id",props.operatorId());params.put("operator_id_type","1");}
    return params;
  }
  private static String encode(String v){return URLEncoder.encode(v,StandardCharsets.UTF_8);}
  @Override public Map<String,Object> list(long start,long end,int page){
    if(start<=0||end<=start||end-start>31*86400L||page<1||page>10000)throw VodErrors.invalid("请选择不超过 31 天的录制时间范围。");
    var body=get("/v1/corp/records",Map.of("start_time",Long.toString(start),"end_time",Long.toString(end),"page",Integer.toString(page),"page_size","20"));
    var rows=new ArrayList<Map<String,Object>>();
    for(var r:body.path("record_meetings")){long time=r.path("media_start_time").asLong();rows.add(Maps.map("id",r.path("meeting_record_id").asText(),"name",r.path("subject").asText(),"startTime",time>100000000000L?time/1000:time,"state",r.path("state").asText()));}
    return Maps.map("items",rows,"page",page,"total",body.path("total_count").asInt(),"totalPages",body.path("total_page").asInt());
  }
  @Override public List<RecordingFile> files(String id){
    if(id==null||!id.matches("[A-Za-z0-9_-]{1,128}"))throw VodErrors.invalid("录制编号无效。");
    var body=get("/v1/addresses",Map.of("meeting_record_id",id));
    var files=new ArrayList<RecordingFile>();
    for(var f:body.path("record_files")){
      String transcript="";for(var t:f.path("meeting_summary"))if("txt".equalsIgnoreCase(t.path("file_type").asText())){transcript=t.path("download_address").asText();break;}
      if("mp4".equalsIgnoreCase(f.path("download_address_file_type").asText()))files.add(new RecordingFile(f.path("record_file_id").asText(),body.path("subject").asText("会议录像"),f.path("record_size").asLong(0),f.path("download_address").asText(),transcript));
    }
    return files;
  }
}
