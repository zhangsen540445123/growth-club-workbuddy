package com.growthclub.vod;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VodRulesTest {
  @Test void recordingAddressUsesEnterpriseUserid(){
    var gateway=new TencentMeetingGateway(new MeetingProperties("app","sdk","key","secret","operator"),new com.fasterxml.jackson.databind.ObjectMapper());
    var params=gateway.parameters("/v1/addresses",java.util.Map.of("meeting_record_id","record"));
    assertEquals("operator",params.get("userid"));assertFalse(params.containsKey("operator_id_type"));
    assertEquals("1",gateway.parameters("/v1/corp/records",java.util.Map.of()).get("operator_id_type"));
  }
  @Test void callbackRequiresExactUrlKeyAndFreshTimestamp(){
    String url="https://growth.example/api/vod/callback",key="ExampleKey123",timestamp="1800000000";
    String signature=VodCallback.digest("MD5",url+"|"+timestamp+"|"+key);
    assertTrue(VodCallback.authentic(url,key,timestamp,signature,1800000000L));
    assertFalse(VodCallback.authentic(url,key,timestamp,signature,1800000301L));
    assertFalse(VodCallback.authentic(url+"/",key,timestamp,signature,1800000000L));
    assertFalse(VodCallback.authentic(url,"",timestamp,signature,1800000000L));
    assertFalse(VodCallback.authentic(url,key,"invalid",signature,1800000000L));
  }
  @Test void meetingSignatureIsDeterministicAndBindsQuery(){
    String a=TencentMeetingGateway.signature("key","secret","42","1800000000","/v1/addresses?a=b");
    assertEquals(a,TencentMeetingGateway.signature("key","secret","42","1800000000","/v1/addresses?a=b"));
    assertNotEquals(a,TencentMeetingGateway.signature("key","secret","42","1800000000","/v1/addresses?a=c"));
    assertEquals(64,java.util.Base64.getDecoder().decode(a).length);
  }
  @Test void sourceDownloadAcceptsOnlyHttpsTencentHosts(){
    assertNotNull(MediaDownload.validate("https://test.cos.ap-shanghai.myqcloud.com/video.mp4?sign=x",true));
    for(String url:new String[]{"http://test.myqcloud.com/video","https://test.myqcloud.com.evil.test/video","https://localhost/video","https://127.0.0.1/video","file:///tmp/movie","https://user:pass@test.myqcloud.com/video","https://test.myqcloud.com:8080/video"})
      assertThrows(com.growthclub.common.ApiException.class,()->MediaDownload.validate(url,true));
  }
}
