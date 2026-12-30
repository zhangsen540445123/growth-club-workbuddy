package com.growthclub.vod;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class VodEventTest {
  private static final ObjectMapper JSON=new ObjectMapper();
  private VodEvent event(String body)throws Exception{return VodEvent.parse(JSON.readTree(body));}
  @Test void officialUploadShapeNeverPersistsSignedUrlOrExtend()throws Exception{
    var value=event("""
      {"Status":"success","EventTime":"2026-12-30T12:00:00Z","EventType":"FileUploadComplete","VideoId":"video1","Size":1439213,"FileUrl":"https://example.test/a?Signature=secret","Extend":"private-data"}
      """);
    assertEquals("video1",value.videoId());assertFalse(value.json(JSON).contains("secret"));assertFalse(value.json(JSON).contains("private-data"));
  }
  @Test void canonicalSummaryIgnoresPropertyAndStreamOrder()throws Exception{
    var first=event("""
      {"EventType":"TranscodeComplete","EventTime":"2026-12-30T12:00:00Z","VideoId":"video1","Status":"fail","StreamInfos":[{"JobId":"a","Status":"success","Format":"mp4"},{"JobId":"b","Status":"fail","Format":"m3u8"}]}
      """);
    var second=event("""
      {"Status":"fail","VideoId":"video1","EventTime":"2026-12-30T12:00:00.000Z","EventType":"TranscodeComplete","StreamInfos":[{"Format":"m3u8","Status":"fail","JobId":"b"},{"Format":"mp4","Status":"success","JobId":"a","FileUrl":"https://ignored.example"}]}
      """);
    assertEquals(first.json(JSON),second.json(JSON));
  }
  @Test void streamJobsAndResultsRemainDistinct()throws Exception{
    String body="{\"EventType\":\"StreamTranscodeComplete\",\"EventTime\":\"2026-12-30T12:00:00Z\",\"VideoId\":\"v1\",\"Status\":\"success\",\"JobId\":\"a\",\"Format\":\"mp4\"}";
    assertNotEquals(event(body).json(JSON),event(body.replace("\"a\"","\"b\"")).json(JSON));
    assertNotEquals(event(body).json(JSON),event(body.replace("success","fail")).json(JSON));
  }
  @Test void deletionUsesMediaIdAndChecksResourceType()throws Exception{
    String body="{\"EventType\":\"DeleteMediaComplete\",\"EventTime\":\"2026-12-30T12:00:00Z\",\"MediaId\":\"v1\",\"MediaType\":\"video\",\"Status\":\"success\",\"DeleteType\":\"all\"}";
    assertEquals("v1",event(body).videoId());assertNull(event(body.replace("\"video\"","\"image\"")));
    assertThrows(ApiException.class,()->event(body.replace("\"all\"","\"invalid\"")));
  }
  @Test void malformedKnownEventsAreRejectedAndUnknownEventsIgnored()throws Exception{
    assertNull(event("{\"EventType\":\"SnapshotComplete\"}"));
    for(String body:List.of("[]","null","{}","{\"EventType\":\"FileUploadComplete\"}"))assertThrows(ApiException.class,()->event(body));
  }
  @Test void callbackConfigurationMustBePairedAndHttps(){
    for(var pair:List.of(List.of("",""),List.of("https://example.test/api/vod/callback","key"))){
      var props=properties(pair.get(0),pair.get(1));assertDoesNotThrow(()->new VodEnvironment(new JdbcTemplate(),props).validateSettings());
    }
    for(var pair:List.of(List.of("","key"),List.of("https://example.test/callback",""),List.of("http://example.test/callback","key"),List.of("https://user:pass@example.test/callback","key"),List.of("https:///callback","key")))
      assertThrows(ApiException.class,()->new VodEnvironment(new JdbcTemplate(),properties(pair.get(0),pair.get(1))).validateSettings());
  }
  private VodProperties properties(String url,String key){return new VodProperties(true,"test","cn-shanghai","app-1000000","","","123","aacb547346d615b26f9f9aecaba4e4e0","oss",600,url,key,21474836480L,7,false);}
}
