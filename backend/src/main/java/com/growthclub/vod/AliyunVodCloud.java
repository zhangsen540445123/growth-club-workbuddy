package com.growthclub.vod;

import com.aliyuncs.*;
import com.aliyuncs.exceptions.ClientException;
import com.aliyuncs.http.*;
import com.aliyuncs.profile.DefaultProfile;
import com.aliyun.oss.*;
import com.aliyun.oss.model.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;

@Component
public class AliyunVodCloud implements VodCloud {
  private final VodProperties props;
  private final ObjectMapper json;
  public AliyunVodCloud(VodProperties props,ObjectMapper json){this.props=props;this.json=json;}
  @Override public void verifyConfiguration(){
    var category=call("GetCategories",Map.of("CateId",props.categoryId())).path("Category");
    if(!("growth-"+props.environment()).equals(category.path("CateName").asText()))
      throw VodErrors.unavailable("vod_category_mismatch","VOD 分类名称必须为 growth-"+props.environment()+"，请检查环境隔离配置。");
    var group=call("GetTranscodeTemplateGroup",Map.of("TranscodeTemplateGroupId",props.templateGroupId())).path("TranscodeTemplateGroup");
    if(group.isMissingNode()||group.isEmpty())throw VodErrors.unavailable("vod_template_missing","VOD 转码模板不存在。");
    if(!props.appId().equals(group.path("AppId").asText()))throw VodErrors.unavailable("vod_template_mismatch","VOD 转码模板不属于当前应用。");
    validateTemplates(group.path("TranscodeTemplateList"));
  }
  void validateTemplates(JsonNode templates){
    var formats=new HashSet<String>();
    try{
      for(var template:templates){
        var container=configuration(template.path("Container"));var video=configuration(template.path("Video"));var audio=configuration(template.path("Audio"));
        String format=container.path("Format").asText().toLowerCase(Locale.ROOT);
        if(Set.of("mp4","m3u8").contains(format)&&"H.264".equalsIgnoreCase(video.path("Codec").asText())
            &&"AAC".equalsIgnoreCase(audio.path("Codec").asText())&&!video.path("Remove").asBoolean()
            &&!"OD".equals(template.path("Definition").asText())&&template.path("EncryptSetting").asText().isBlank())formats.add(format);
      }
    }catch(IOException error){throw VodErrors.unavailable("vod_template_invalid","VOD 转码模板配置无法识别。");}
    if(!formats.containsAll(Set.of("mp4","m3u8")))throw VodErrors.unavailable("vod_template_invalid","转码模板需要同时包含 H.264/AAC 的非加密 MP4、HLS 输出。");
  }
  private JsonNode configuration(JsonNode value)throws IOException{return value.isTextual()?json.readTree(value.asText()):value;}
  private JsonNode call(String action,Map<String,String> params){
    if(props.accessKeyId().isBlank()||props.accessKeySecret().isBlank())throw VodErrors.unavailable("vod_credentials_missing","请配置 VOD 调用凭据。");
    var profile=DefaultProfile.getProfile(props.region(),props.accessKeyId(),props.accessKeySecret());
    var client=new DefaultAcsClient(profile);
    try{
      CommonRequest request=new CommonRequest();request.setSysProtocol(ProtocolType.HTTPS);request.setSysMethod(MethodType.POST);
      request.setSysDomain("vod."+props.region()+".aliyuncs.com");request.setSysVersion("2017-03-21");request.setSysAction(action);
      request.setSysConnectTimeout(10000);request.setSysReadTimeout(30000);
      params.forEach(request::putQueryParameter);
      return json.readTree(client.getCommonResponse(request).getData());
    }catch(ClientException e){
      String code=e.getErrCode()==null?"Unknown":e.getErrCode();
      if(action.equals("GetVideoInfo")&&Set.of("InvalidVideo.NotFound","InvalidVideoId.NotFound","InvalidReferenceMediaInfo.NotFound").contains(code))return com.fasterxml.jackson.databind.node.MissingNode.getInstance();
      boolean denied=code.contains("Forbidden")||code.contains("AccessKey")||code.contains("Signature")||code.contains("Unauthorized");
      throw new com.growthclub.common.ApiException(denied?503:502,denied?"vod_auth_failed":"vod_api_failed",
          denied?"VOD 凭据或调用权限不可用，请管理员检查配置。":"VOD 服务暂时不可用，请稍后重试。");
    }catch(IOException e){throw VodErrors.unavailable("vod_response_invalid","VOD 返回内容无法识别。");}
    finally{client.shutdown();}
  }
  @Override public JsonNode info(String id,String reference){
    var result=call("GetVideoInfo",id==null||id.isBlank()?Map.of("ReferenceId",reference):Map.of("VideoId",id));
    if(result.isMissingNode())return result;
    var video=result.path("Video");
    if(!video.isObject()||video.path("VideoId").asText().isBlank())throw VodErrors.unavailable("vod_response_invalid","VOD 返回内容无法识别。");
    return video;
  }
  @Override public Ticket create(String reference,String title,long size){
    var data=new LinkedHashMap<String,String>();
    data.put("AppId",props.appId());data.put("ReferenceId",reference);data.put("FileName",reference+".mp4");
    String cloudTitle="[growth-"+props.environment()+"] "+title;
    data.put("Title",cloudTitle.substring(0,Math.min(128,cloudTitle.length())));
    data.put("FileSize",Long.toString(size));data.put("CateId",props.categoryId());data.put("Tags","growth,"+"growth-"+props.environment());
    data.put("TemplateGroupId",props.templateGroupId());
    try{
      var custom=json.createObjectNode();custom.putObject("Extend").put("environment",props.environment()).put("referenceId",reference);
      if(!props.callbackUrl().isBlank())custom.putObject("MessageCallback").put("CallbackURL",props.callbackUrl()).put("CallbackType","http");
      data.put("UserData",json.writeValueAsString(custom));
    }catch(IOException e){throw new IllegalStateException(e);}
    return ticket(call("CreateUploadVideo",data));
  }
  @Override public Ticket refresh(String id){return ticket(call("RefreshUploadVideo",Map.of("VideoId",id)));}
  private Ticket ticket(JsonNode data){
    try{
      var auth=json.readTree(Base64.getDecoder().decode(data.path("UploadAuth").asText()));
      var address=json.readTree(Base64.getDecoder().decode(data.path("UploadAddress").asText()));
      String endpoint=address.path("Endpoint").asText();
      if(!endpoint.startsWith("http"))endpoint="https://"+endpoint;
      endpoint=endpoint.replaceFirst("^http:","https:");
      URI uri=URI.create(endpoint);
      if(!"https".equals(uri.getScheme())||uri.getHost()==null||!uri.getHost().endsWith(".aliyuncs.com")||uri.getUserInfo()!=null)throw new IllegalArgumentException();
      return new Ticket(data.path("VideoId").asText(),endpoint,address.path("Bucket").asText(),address.path("FileName").asText(),
          auth.path("AccessKeyId").asText(),auth.path("AccessKeySecret").asText(),auth.path("SecurityToken").asText());
    }catch(Exception e){throw VodErrors.unavailable("vod_response_invalid","VOD 上传凭据无法识别。");}
  }
  private OSS oss(Ticket t){
    ClientBuilderConfiguration conf=new ClientBuilderConfiguration();conf.setConnectionTimeout(10000);conf.setSocketTimeout(30000);conf.setMaxErrorRetry(0);
    return new OSSClientBuilder().build(t.endpoint,t.accessKeyId,t.accessKeySecret,t.securityToken,conf);
  }
  @Override public String begin(Ticket t){var c=oss(t);try{return c.initiateMultipartUpload(new InitiateMultipartUploadRequest(t.bucket,t.key)).getUploadId();}finally{c.shutdown();}}
  @Override public List<Part> parts(Ticket t,String id){
    var c=oss(t);try{
      var result=new ArrayList<Part>();var req=new ListPartsRequest(t.bucket,t.key,id);
      PartListing page;do{page=c.listParts(req);for(var p:page.getParts())result.add(new Part(p.getPartNumber(),p.getETag(),p.getSize()));req.setPartNumberMarker(page.getNextPartNumberMarker());}while(page.isTruncated());
      return result;
    }finally{c.shutdown();}
  }
  @Override public Part upload(Ticket t,String id,int number,Path file,long offset,long size){
    var c=oss(t);try(var input=new FileInputStream(file.toFile())){
      input.skipNBytes(offset);var req=new UploadPartRequest(t.bucket,t.key,id,number,input,size);
      var part=c.uploadPart(req).getPartETag();return new Part(number,part.getETag(),size);
    }catch(IOException e){throw VodErrors.unavailable("vod_source_missing","本地中转文件不可读取。");}finally{c.shutdown();}
  }
  @Override public void complete(Ticket t,String id,List<Part> parts){
    var c=oss(t);try{c.completeMultipartUpload(new CompleteMultipartUploadRequest(t.bucket,t.key,id,new ArrayList<>(parts.stream().map(p->new PartETag(p.number(),p.etag())).toList())));}finally{c.shutdown();}
  }
  @Override public List<Variant> playback(String id){
    JsonNode response=call("GetPlayInfo",Map.of("VideoId",id,"OutputType",props.outputType(),"AuthTimeout",Integer.toString(props.authSeconds()),"Formats","mp4,m3u8","StreamType","video","ResultType","Single"));
    var result=new ArrayList<Variant>();
    for(var p:response.path("PlayInfoList").path("PlayInfo")){
      String format=p.path("Format").asText(),url=p.path("PlayURL").asText();
      if(!Set.of("mp4","m3u8").contains(format)||"OD".equals(p.path("Definition").asText())||p.path("Encrypt").asInt()!=0)continue;
      URI uri;try{uri=URI.create(url);}catch(Exception e){continue;}
      if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null)continue;
      String query=uri.getRawQuery();
      if(query==null||!(query.contains("Signature=")&&query.contains("Expires=")||query.contains("auth_key=")))
        throw VodErrors.unavailable("vod_unsigned_url","VOD 播放地址未启用时效鉴权，请检查存储权限或域名鉴权配置。");
      result.add(new Variant(url,format,p.path("Definition").asText(),p.path("Width").asInt(),p.path("Height").asInt(),p.path("Bitrate").asDouble()));
    }
    return result;
  }
  @Override public void delete(String id){call("DeleteVideo",Map.of("VideoIds",id));}
}
