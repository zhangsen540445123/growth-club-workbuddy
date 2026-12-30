package com.growthclub.vod;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiException;
import java.time.Instant;
import java.util.*;

record VodEvent(String type,String videoId,String time,String status,String deleteType,Map<String,Object> summary) {
  static final Set<String> TYPES=Set.of("FileUploadComplete","StreamTranscodeComplete","TranscodeComplete","DeleteMediaComplete");
  static VodEvent parse(JsonNode node){
    if(node==null||!node.isObject())throw invalid();
    String type=text(node,"EventType",80,true);
    if(!TYPES.contains(type))return null;
    String time=text(node,"EventTime",40,true);
    try{time=Instant.parse(time).toString();}catch(Exception error){throw invalid();}
    String status=text(node,"Status",16,true);
    if(!Set.of("success","fail").contains(status))throw invalid();
    boolean deletion=type.equals("DeleteMediaComplete");
    String video=identifier(node,deletion?"MediaId":"VideoId",true),deleteType="";
    var summary=new TreeMap<String,Object>();
    summary.put("eventType",type);summary.put("mediaId",video);summary.put("eventTime",time);summary.put("status",status);
    if(deletion){
      String mediaType=text(node,"MediaType",24,true);
      deleteType=text(node,"DeleteType",24,true);
      if(!Set.of("all","mezzanine","stream").contains(deleteType))throw invalid();
      if(!mediaType.equals("video"))return null;
      summary.put("deleteType",deleteType);
      String jobs=text(node,"JobIds",8192,false);
      if(!jobs.isBlank()){
        var ids=new TreeSet<String>();for(String id:jobs.split(",",-1)){if(!id.matches("[A-Za-z0-9_.-]{1,128}"))throw invalid();ids.add(id);}
        if(ids.size()>64)throw invalid();summary.put("jobs",ids);
      }
    }
    for(String key:List.of("JobId","ErrorCode","Format","Definition","TranscodeTemplateGroupId")){
      String value=identifier(node,key,false);if(!value.isBlank())summary.put(key,value);
    }
    if(status.equals("fail"))summary.put("errorSummary","Cloud operation failed; inspect the VOD console.");
    if(node.has("StreamInfos")){
      var streams=node.get("StreamInfos");if(!streams.isArray()||streams.size()>64)throw invalid();
      var normalized=new ArrayList<String>();
      for(var stream:streams){
        if(!stream.isObject())throw invalid();
        String result=text(stream,"Status",16,true);if(!Set.of("success","fail").contains(result))throw invalid();
        normalized.add(String.join("|",identifier(stream,"JobId",false),identifier(stream,"Format",false),identifier(stream,"Definition",false),result,identifier(stream,"ErrorCode",false)));
      }
      Collections.sort(normalized);summary.put("streams",normalized);
    }
    return new VodEvent(type,video,time,status,deleteType,summary);
  }
  String json(ObjectMapper mapper){try{return mapper.writeValueAsString(summary);}catch(Exception error){throw new IllegalStateException(error);}}
  private static String identifier(JsonNode node,String key,boolean required){
    String value=text(node,key,128,required);
    if(!value.isEmpty()&&!value.matches("[A-Za-z0-9_.-]+"))throw invalid();
    if((key.equals("MediaId")||key.equals("VideoId"))&&value.length()>64)throw invalid();return value;
  }
  private static String text(JsonNode node,String key,int max,boolean required){
    var value=node.get(key);if(value==null||value.isNull()){if(required)throw invalid();return "";}
    if(!value.isTextual()||value.asText().length()>max||required&&value.asText().isBlank())throw invalid();return value.asText();
  }
  static ApiException invalid(){return ApiException.badRequest("vod_callback_invalid","回调字段无效。");}
}
