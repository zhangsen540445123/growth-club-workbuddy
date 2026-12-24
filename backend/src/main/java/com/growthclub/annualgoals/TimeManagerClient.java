package com.growthclub.annualgoals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

@Component
public class TimeManagerClient {
  private static final Logger log=LoggerFactory.getLogger(TimeManagerClient.class);
  private static final Set<String> STATUSES=Set.of("ok","no_match","no_goals");
  private final TimeManagerProperties config;
  private final ObjectMapper json;
  private final HttpClient http;
  private final ThreadPoolExecutor workers;
  private final Duration budget;

  @org.springframework.beans.factory.annotation.Autowired
  public TimeManagerClient(TimeManagerProperties config,ObjectMapper json) {
    this(config,json,HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).followRedirects(HttpClient.Redirect.NEVER).build(),Duration.ofSeconds(5));
  }
  TimeManagerClient(TimeManagerProperties config,ObjectMapper json,HttpClient http,Duration budget) {
    this.config=config; this.json=json;
    this.http=http; this.budget=budget;
    workers=new ThreadPoolExecutor(0,4,30,TimeUnit.SECONDS,new SynchronousQueue<>(),r->{Thread t=new Thread(r,"annual-goals-query");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
  }
  public record Result(String status,JsonNode categories) {}

  public Result query(String phone,int year) {
    if(!config.isEnabled())return new Result("disabled",null);
    URI endpoint=endpoint();
    if(endpoint==null||config.getAk().isBlank()||config.getSk().isBlank())return new Result("not_configured",null);
    long started=System.nanoTime();
    Future<Result> future=null;
    Result result;
    try {
      String requestId=MDC.get("requestId");
      future=workers.submit(()->send(endpoint,phone,year,requestId));
      result=future.get(budget.toMillis(),TimeUnit.MILLISECONDS);
    } catch(RejectedExecutionException e) { result=new Result("busy",null); }
    catch(TimeoutException e) { result=new Result("timeout",null); }
    catch(InterruptedException e) { Thread.currentThread().interrupt(); result=new Result("unavailable",null); }
    catch(ExecutionException e) { result=new Result("unavailable",null); }
    finally { if(future!=null&&!future.isDone())future.cancel(true); }
    log.info("annual_goals_upstream status={} elapsed_ms={}",result.status(),TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started));
    return result;
  }
  private Result send(URI endpoint,String phone,int year,String requestId) throws Exception {
    var builder=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(5))
        .header("Content-Type","application/json").header("X-API-AK",config.getAk()).header("X-API-SK",config.getSk())
        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("phone",phone,"year",year))));
    if(requestId!=null)builder.header("X-Request-ID",requestId);
    HttpRequest request=builder.build();
    var response=http.send(request,HttpResponse.BodyHandlers.ofString());
    if(response.statusCode()==401||response.statusCode()==403)return new Result("auth_failed",null);
    if(response.statusCode()!=200)return new Result("unavailable",null);
    JsonNode body=json.readTree(response.body()),data=body.path("data");
    String status=data.path("status").asText();
    if(body.path("code").asInt()!=200||data.path("year").asInt()!=year||!STATUSES.contains(status)||!data.path("categories").isObject())
      return new Result("invalid_response",null);
    var categories=json.createObjectNode();
    for(String key:AnnualGoalsService.KEYS){
      var source=data.path("categories").path(key);
      var goals=categories.putArray(key);
      if(source.isMissingNode())continue;
      if(!source.isArray())return new Result("invalid_response",null);
      for(JsonNode goal:source){
        if(!goal.isObject()||!goal.path("id").isTextual()||!goal.path("title").isTextual())return new Result("invalid_response",null);
        var target=goals.addObject();
        target.put("id",goal.path("id").asText());target.put("title",goal.path("title").asText());
        target.put("completed",!key.equals("core")&&goal.path("completed").asBoolean());target.put("isFrogGoal",goal.path("isFrogGoal").asBoolean());
        for(String field:List.of("sortOrder","createdAt","completedAt")){
          JsonNode value=goal.path(field);
          if(field.equals("sortOrder")?value.isIntegralNumber():value.isTextual())target.set(field,value);
        }
      }
    }
    return new Result(status,categories);
  }
  private URI endpoint() {
    try {
      String base=config.getBaseUrl().replaceAll("/+$","");
      URI uri=URI.create(base);
      if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getRawUserInfo()!=null||uri.getRawQuery()!=null||uri.getRawFragment()!=null)return null;
      return URI.create(base+(base.endsWith("/api")?"":"/api")+"/third-party/annual-goals/query");
    } catch(RuntimeException e){return null;}
  }
  @PreDestroy public void close(){workers.shutdownNow();http.shutdownNow();}
}
