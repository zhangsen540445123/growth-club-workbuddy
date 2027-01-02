package com.growthclub.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiException;
import com.growthclub.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.client.ExpectedCount.*;

class WeChatTokenRefreshTest {
  static final String TOKEN="https://api.weixin.qq.com/cgi-bin/stable_token";
  static final String PHONE="https://api.weixin.qq.com/wxa/business/getuserphonenumber?access_token=";
  static final String SUCCESS="{\"errcode\":0,\"phone_info\":{\"purePhoneNumber\":\"13800138000\"}}";
  final AtomicLong clock=new AtomicLong();
  final RestTemplate rest=new RestTemplate();
  final MockRestServiceServer server=MockRestServiceServer.bindTo(rest).ignoreExpectOrder(true).build();
  final WeChatClient client=new WeChatClient(new AppProperties(null,null,new AppProperties.Wechat("app","secret"),null,null),new ObjectMapper(),rest,clock::get);

  void token(String value,int seconds){
    server.expect(once(),requestTo(TOKEN)).andExpect(content().json("{\"force_refresh\":false,\"grant_type\":\"client_credential\",\"appid\":\"app\",\"secret\":\"secret\"}",true))
      .andRespond(withSuccess("{\"access_token\":\""+value+"\",\"expires_in\":"+seconds+"}",MediaType.APPLICATION_JSON));
  }
  void phone(String value,String response){server.expect(once(),requestTo(PHONE+value)).andExpect(content().json("{\"code\":\"authorization\"}",true)).andRespond(withSuccess(response,MediaType.APPLICATION_JSON));}

  @ParameterizedTest @ValueSource(ints={40001,40014,42001})
  void invalidTokenReloadsAndRetriesOriginalAuthorizationOnce(int code){
    token("old",7200);phone("old","{\"errcode\":"+code+"}");
    token("new",7200);phone("new",SUCCESS);
    assertEquals("13800138000",client.getPhoneNumber("authorization"));server.verify();
  }

  @Test void repeatedTokenFailureIsBoundedAndDiscardsBadCache(){
    token("old",7200);phone("old","{\"errcode\":42001}");
    token("new",7200);phone("new","{\"errcode\":42001,\"errmsg\":\"private-token\"}");
    var error=assertThrows(ApiException.class,()->client.getPhoneNumber("authorization"));
    assertEquals("wechat_phone_failed",error.getErrorCode());assertFalse(error.getMessage().contains("private-token"));
    server.verify();server.reset();token("recovered",7200);phone("recovered",SUCCESS);
    assertEquals("13800138000",client.getPhoneNumber("authorization"));server.verify();
  }

  @ParameterizedTest @ValueSource(ints={40029,40163,45011})
  void nonTokenFailuresNeverReplayConsumableCode(int code){
    token("valid",7200);phone("valid","{\"errcode\":"+code+",\"errmsg\":\"private-payload\"}");
    var error=assertThrows(ApiException.class,()->client.getPhoneNumber("authorization"));
    assertFalse(error.getMessage().contains("private-payload"));
    if(code!=45011)assertEquals("手机号授权已失效，请重新点击授权。",error.getMessage());server.verify();
  }

  @Test void transportErrorsDoNotReplayPhoneAuthorization(){
    token("valid",7200);server.expect(once(),requestTo(PHONE+"valid")).andRespond(withException(new java.net.SocketTimeoutException()));
    assertThrows(ApiException.class,()->client.getPhoneNumber("authorization"));server.verify();
  }

  @Test void cacheUsesRemainingLifetimeWithSafetyMargin(){
    token("short",100);phone("short",SUCCESS);
    assertEquals("13800138000",client.getPhoneNumber("authorization"));server.verify();server.reset();
    clock.set(TimeUnit.SECONDS.toNanos(89));phone("short",SUCCESS);
    assertEquals("13800138000",client.getPhoneNumber("authorization"));server.verify();server.reset();
    clock.set(TimeUnit.SECONDS.toNanos(90));token("fresh",7200);phone("fresh",SUCCESS);
    assertEquals("13800138000",client.getPhoneNumber("authorization"));server.verify();
  }

  @Test void coldConcurrentRequestsShareOneTokenLoad() throws Exception {
    token("shared",7200);
    server.expect(times(8),requestTo(PHONE+"shared")).andRespond(withSuccess(SUCCESS,MediaType.APPLICATION_JSON));
    var start=new CountDownLatch(1);
    try(var pool=Executors.newFixedThreadPool(8)){
      var requests=new java.util.ArrayList<Future<String>>();
      for(int i=0;i<8;i++)requests.add(pool.submit(()->{await(start);return client.getPhoneNumber("authorization");}));
      start.countDown();for(var request:requests)assertEquals("13800138000",request.get(15,TimeUnit.SECONDS));
    }
    server.verify();
  }

  @Test void zeroLifetimeTokenIsNeverReused(){
    token("expired",0);phone("expired",SUCCESS);
    assertEquals("13800138000",client.getPhoneNumber("authorization"));server.verify();server.reset();
    token("fresh",7200);phone("fresh",SUCCESS);
    assertEquals("13800138000",client.getPhoneNumber("authorization"));server.verify();
  }

  @Test void failedRefreshIsNotCached(){
    token("old",7200);phone("old","{\"errcode\":42001}");
    server.expect(once(),requestTo(TOKEN)).andRespond(withSuccess("{\"errcode\":40164}",MediaType.APPLICATION_JSON));
    assertThrows(ApiException.class,()->client.getPhoneNumber("authorization"));server.verify();server.reset();
    token("recovered",7200);phone("recovered",SUCCESS);
    assertEquals("13800138000",client.getPhoneNumber("authorization"));server.verify();
  }

  @Test void lateRejectionReusesNewerTokenInsteadOfRefreshingAgain() throws Exception {
    token("old",7200);phone("old",SUCCESS);client.getPhoneNumber("authorization");server.verify();server.reset();
    var bothUsingOld=new CountDownLatch(2);var newUsed=new CountDownLatch(1);var rejected=new AtomicInteger();
    server.expect(twice(),requestTo(PHONE+"old")).andRespond(request->{
      int sequence=rejected.incrementAndGet();bothUsingOld.countDown();
      await(bothUsingOld);if(sequence==2)await(newUsed);
      return withSuccess("{\"errcode\":42001}",MediaType.APPLICATION_JSON).createResponse(request);
    });
    token("new",7200);
    server.expect(twice(),requestTo(PHONE+"new")).andRespond(request->{newUsed.countDown();return withSuccess(SUCCESS,MediaType.APPLICATION_JSON).createResponse(request);});
    try(var pool=Executors.newFixedThreadPool(2)){
      var first=pool.submit(()->client.getPhoneNumber("authorization"));var second=pool.submit(()->client.getPhoneNumber("authorization"));
      assertEquals("13800138000",first.get(15,TimeUnit.SECONDS));assertEquals("13800138000",second.get(15,TimeUnit.SECONDS));
    }
    server.verify();
  }

  @Test void postLinksUseSameBoundedRecovery(){
    token("old",7200);String url="https://api.weixin.qq.com/wxa/generate_urllink?access_token=";
    server.expect(requestTo(url+"old")).andRespond(withSuccess("{\"errcode\":42001}",MediaType.APPLICATION_JSON));
    token("new",7200);server.expect(requestTo(url+"new")).andRespond(withSuccess("{\"errcode\":0,\"url_link\":\"https://wxaurl.cn/fixture\"}",MediaType.APPLICATION_JSON));
    assertEquals("https://wxaurl.cn/fixture",client.getPostLink(9,"release"));server.verify();
  }

  static void await(CountDownLatch latch){
    try{assertTrue(latch.await(10,TimeUnit.SECONDS),"Concurrent requests timed out");}
    catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
  }
}
