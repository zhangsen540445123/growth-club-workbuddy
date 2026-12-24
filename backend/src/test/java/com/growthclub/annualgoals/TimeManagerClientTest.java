package com.growthclub.annualgoals;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TimeManagerClientTest {
  TimeManagerProperties config(){var c=new TimeManagerProperties();c.setEnabled(true);c.setBaseUrl("https://tm.example/api/");c.setAk("test-ak");c.setSk("test-sk");return c;}
  @SuppressWarnings("unchecked") HttpResponse<String> response(int status,String body){var r=(HttpResponse<String>)mock(HttpResponse.class);when(r.statusCode()).thenReturn(status);when(r.body()).thenReturn(body);return r;}

  @Test void disabledMissingConfigurationAndHttpNeverMakeRequests() throws Exception {
    var http=mock(HttpClient.class);var c=config();
    try(var ignored=new ClientScope(new TimeManagerClient(c,new ObjectMapper(),http,Duration.ofMillis(200)))){
      c.setEnabled(false);assertEquals("disabled",ignored.client.query("13800000000",2026).status());
      c.setEnabled(true);c.setSk("");assertEquals("not_configured",ignored.client.query("13800000000",2026).status());
      c.setSk("secret");c.setBaseUrl("http://tm.example");assertEquals("not_configured",ignored.client.query("13800000000",2026).status());
      verify(http,never()).send(any(),any());
    }
  }
  @Test void upstreamErrorsRemainOptionalDataAndCannotBecomeMemberUnauthorized() throws Exception {
    var http=mock(HttpClient.class);
    try(var scope=new ClientScope(new TimeManagerClient(config(),new ObjectMapper(),http,Duration.ofSeconds(1)))){
      for(int status:new int[]{401,403,404,500}){
        var reply=response(status,"");when(http.send(any(),any(HttpResponse.BodyHandler.class))).thenReturn(reply);
        assertEquals(status==401||status==403?"auth_failed":"unavailable",scope.client.query("13800000000",2026).status());
      }
      var valid=response(200,"{\"code\":200,\"data\":{\"year\":2026,\"status\":\"ok\",\"categories\":{}}}");
      when(http.send(any(),any(HttpResponse.BodyHandler.class))).thenReturn(valid);
      assertEquals("ok",scope.client.query("13800000000",2026).status());
      var captor=org.mockito.ArgumentCaptor.forClass(HttpRequest.class);verify(http,times(5)).send(captor.capture(),any());
      assertEquals("https://tm.example/api/third-party/annual-goals/query",captor.getValue().uri().toString());
      assertEquals("test-ak",captor.getValue().headers().firstValue("X-API-AK").orElseThrow());
      var stale=response(200,"{\"code\":200,\"data\":{\"year\":2025,\"status\":\"ok\",\"categories\":{}}}");
      when(http.send(any(),any(HttpResponse.BodyHandler.class))).thenReturn(stale);
      assertEquals("invalid_response",scope.client.query("13800000000",2026).status());
    }
  }
  @Test void hardDeadlineInterruptsBlockedCallAndFourSlotsDoNotQueue() throws Exception {
    var http=mock(HttpClient.class);var entered=new CountDownLatch(4);var interrupted=new CountDownLatch(4);
    when(http.send(any(),any())).thenAnswer(invocation->{entered.countDown();try{new CountDownLatch(1).await();}catch(InterruptedException e){interrupted.countDown();throw e;}return null;});
    try(var scope=new ClientScope(new TimeManagerClient(config(),new ObjectMapper(),http,Duration.ofMillis(600)));var callers=Executors.newFixedThreadPool(4)){
      List<Future<String>> requests=new ArrayList<>();for(int i=0;i<4;i++)requests.add(callers.submit(()->scope.client.query("13800000000",2026).status()));
      assertTrue(entered.await(2,TimeUnit.SECONDS));
      assertEquals("busy",scope.client.query("13800000000",2026).status());
      for(var request:requests)assertEquals("timeout",request.get(2,TimeUnit.SECONDS));
      assertTrue(interrupted.await(1,TimeUnit.SECONDS));
    }
  }
  @Test void responseOnlyExposesGoalDisplayFieldsAndRejectsInvalidCells() throws Exception {
    var http=mock(HttpClient.class);
    try(var scope=new ClientScope(new TimeManagerClient(config(),new ObjectMapper(),http,Duration.ofSeconds(1)))){
      var reply=response(200,"{\"code\":200,\"data\":{\"year\":2026,\"status\":\"ok\",\"categories\":{\"core\":[{\"id\":\"1\",\"title\":\"Focus\",\"completed\":true,\"openid\":\"private\",\"phone\":\"private\"}]}}}");
      when(http.send(any(),any(HttpResponse.BodyHandler.class))).thenReturn(reply);
      var result=scope.client.query("13800000000",2026);
      assertEquals("ok",result.status());var goal=result.categories().path("core").get(0);
      assertFalse(goal.has("openid"));assertFalse(goal.has("phone"));assertFalse(goal.path("completed").asBoolean());
      var invalid=response(200,"{\"code\":200,\"data\":{\"year\":2026,\"status\":\"ok\",\"categories\":{\"work\":{}}}}");
      when(http.send(any(),any(HttpResponse.BodyHandler.class))).thenReturn(invalid);
      assertEquals("invalid_response",scope.client.query("13800000000",2026).status());
    }
  }
  record ClientScope(TimeManagerClient client) implements AutoCloseable {public void close(){client.close();}}
}
