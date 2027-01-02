package com.growthclub.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.growthclub.common.ApiException;
import com.growthclub.common.DiagnosticLog;
import com.growthclub.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

@Component
public class WeChatClient {
  private static final Logger log = LoggerFactory.getLogger(WeChatClient.class);
  private final AppProperties props;
  private final RestTemplate rest;
  private final ObjectMapper mapper;
  private record AccessToken(String value, long usableUntil) {}
  private final LongSupplier nanoTime;
  private final Cache<String, AccessToken> accessTokenCache = Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(100)).build();
  private final Cache<String, String> postLinkCache = Caffeine.newBuilder().maximumSize(5000).expireAfterWrite(Duration.ofDays(20)).build();

  @Autowired
  public WeChatClient(AppProperties props, ObjectMapper mapper) {
    // WeChat rejects chunked JSON requests with HTTP 412; buffer to send an exact Content-Length.
    this(props, mapper, new RestTemplate(new BufferingClientHttpRequestFactory(new SimpleClientHttpRequestFactory())));
  }

  WeChatClient(AppProperties props, ObjectMapper mapper, RestTemplate rest) {
    this(props, mapper, rest, System::nanoTime);
  }

  WeChatClient(AppProperties props, ObjectMapper mapper, RestTemplate rest, LongSupplier nanoTime) {
    this.props = props;
    this.mapper = mapper;
    this.rest = rest;
    this.nanoTime = nanoTime;
  }

  public record Session(String openid, String unionid) {}

  public Session exchangeCode(String code) {
    if (code == null || code.isBlank()) throw ApiException.badRequest("invalid_input", "缺少微信登录 code");
    String appId = props.wechat().appId();
    String secret = props.wechat().appSecret();
    if (appId == null || appId.isBlank() || secret == null || secret.isBlank()) {
      log.warn("wechat_configuration_missing operation=login app_id_present={} app_secret_present={}",
        appId != null && !appId.isBlank(), secret != null && !secret.isBlank());
      throw ApiException.badRequest("wechat_not_configured", "微信登录尚未配置，请配置 WX_APPID 和 WX_APP_SECRET。");
    }
    String url = "https://api.weixin.qq.com/sns/jscode2session?appid=" + appId +
      "&secret=" + secret + "&js_code=" + code + "&grant_type=authorization_code";
    try {
      JsonNode n = exchange("login", url, HttpMethod.GET, HttpEntity.EMPTY);
      if (n.has("errcode") && n.path("errcode").asInt() != 0) {
        throw ApiException.badRequest("wechat_login_failed", "微信登录失败：" + n.path("errmsg").asText());
      }
      String openid = n.path("openid").asText(null);
      if (openid == null || openid.isBlank()) {
        log.warn("wechat_response_invalid operation=login reason=missing_openid");
        throw ApiException.badRequest("wechat_login_failed", "微信登录失败：未返回 openid");
      }
      return new Session(openid, n.path("unionid").asText(null));
    } catch (ApiException e) { throw e; }
    catch (Exception e) { throw ApiException.badRequest("wechat_login_failed", "微信登录失败，请稍后重试。"); }
  }

  public String getPhoneNumber(String code) {
    if (code == null || code.isBlank()) throw ApiException.badRequest("invalid_input", "缺少手机号授权 code");
    String appId = props.wechat().appId();
    String secret = props.wechat().appSecret();
    if (appId == null || appId.isBlank() || secret == null || secret.isBlank()) {
      log.warn("wechat_configuration_missing operation=phone app_id_present={} app_secret_present={}",
        appId != null && !appId.isBlank(), secret != null && !secret.isBlank());
      throw ApiException.badRequest("wechat_not_configured", "微信登录尚未配置，请配置 WX_APPID 和 WX_APP_SECRET。");
    }
    try {
      HttpHeaders headers = new HttpHeaders();
      headers.setContentType(MediaType.APPLICATION_JSON);
      JsonNode n = exchangeWithToken("phone", appId, secret,
        "https://api.weixin.qq.com/wxa/business/getuserphonenumber",
        new HttpEntity<>(Map.of("code", code), headers));
      if (n.path("errcode").asInt(-1) != 0) {
        int error = n.path("errcode").asInt(-1);
        throw ApiException.badRequest("wechat_phone_failed", error == 40029 || error == 40163
          ? "手机号授权已失效，请重新点击授权。" : "获取手机号失败，请稍后重试。");
      }
      String phone = n.path("phone_info").path("purePhoneNumber").asText(null);
      if (phone == null || phone.isBlank()) {
        log.warn("wechat_response_invalid operation=phone reason=missing_phone_number");
        throw ApiException.badRequest("wechat_phone_failed", "获取手机号失败");
      }
      return normalizePhone(phone);
    } catch (ApiException e) { throw e; }
    catch (Exception e) { throw ApiException.badRequest("wechat_phone_failed", "获取手机号失败，请稍后重试。"); }
  }

  public String getPostLink(long postId, String envVersion) {
    if (postId <= 0 || !java.util.List.of("develop", "trial", "release").contains(envVersion))
      throw ApiException.badRequest("invalid_input", "不支持的小程序版本。");
    String appId = props.wechat().appId(), secret = props.wechat().appSecret();
    if (appId == null || appId.isBlank() || secret == null || secret.isBlank())
      throw ApiException.badRequest("wechat_not_configured", "小程序链接尚未配置，请联系管理员。");
    String cacheKey = appId + "/" + envVersion + "/" + postId;
    return postLinkCache.get(cacheKey, key -> {
      try {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        // The configured default page captures post from launch/show query options.
        var body = Map.of("query", "post=" + postId,
          "env_version", envVersion, "is_expire", true, "expire_type", 1, "expire_interval", 30);
        JsonNode response = exchangeWithToken("post_link", appId, secret,
          "https://api.weixin.qq.com/wxa/generate_urllink", new HttpEntity<>(body, headers));
        String link = response.path("url_link").asText("");
        if (response.path("errcode").asInt(0) != 0 || !link.startsWith("https://") || java.net.URI.create(link).getHost() == null)
          throw ApiException.badRequest("wechat_link_failed", "小程序链接生成失败，请稍后重试；也可以生成分享长图。");
        return link;
      } catch (ApiException e) { throw e; }
      catch (Exception e) { throw ApiException.badRequest("wechat_link_failed", "小程序链接生成失败，请稍后重试；也可以生成分享长图。"); }
    });
  }

  private JsonNode exchangeWithToken(String operation, String appId, String secret, String url, HttpEntity<?> entity) throws Exception {
    AccessToken token = getAccessToken(appId, secret, null);
    JsonNode response = exchange(operation, url + "?access_token=" + token.value(), HttpMethod.POST, entity);
    if (!tokenRejected(response)) return response;
    log.info("wechat_token_retry operation={}", operation);
    token = getAccessToken(appId, secret, token);
    response = exchange(operation, url + "?access_token=" + token.value(), HttpMethod.POST, entity);
    if (tokenRejected(response)) accessTokenCache.asMap().remove(appId, token);
    return response;
  }

  private boolean tokenRejected(JsonNode response) {
    int code = response.path("errcode").asInt(0);
    return code == 40001 || code == 40014 || code == 42001;
  }

  // Serialize token loads; a late failure must not discard a newer token from another request.
  private synchronized AccessToken getAccessToken(String appId, String secret, AccessToken rejected) {
    AccessToken cached = accessTokenCache.getIfPresent(appId);
    if (cached != null && cached != rejected && nanoTime.getAsLong() - cached.usableUntil() < 0) {
      log.info("wechat_token_cache result=hit");
      return cached;
    }
    accessTokenCache.invalidate(appId);
    log.info("wechat_token_cache result=miss");
    try {
      HttpHeaders headers = new HttpHeaders();
      headers.setContentType(MediaType.APPLICATION_JSON);
      // Normal stable-token retrieval avoids invalidating tokens used by other deployments.
      Map<String,Object> body = Map.of("grant_type","client_credential","appid",appId,"secret",secret,"force_refresh",false);
      long started = nanoTime.getAsLong();
      JsonNode n = exchange("stable_token", "https://api.weixin.qq.com/cgi-bin/stable_token",
        HttpMethod.POST, new HttpEntity<>(body, headers));
      String token = n.path("access_token").asText(null);
      if (n.path("errcode").asInt(0) != 0 || token == null || token.isBlank()) {
        log.warn("wechat_response_invalid operation=stable_token reason=missing_access_token");
        throw new IllegalStateException("missing access token");
      }
      long lifetime = Math.max(0, Math.min(7200, n.path("expires_in").asLong(7200)));
      long usableSeconds = Math.max(0, lifetime - Math.min(120, Math.max(1, lifetime / 10)));
      AccessToken fresh = new AccessToken(token, started + TimeUnit.SECONDS.toNanos(usableSeconds));
      if (nanoTime.getAsLong() - fresh.usableUntil() < 0) accessTokenCache.put(appId, fresh);
      return fresh;
    } catch (Exception e) { throw new IllegalStateException("Cannot get WeChat access token", e); }
  }

  private JsonNode exchange(String operation, String url, HttpMethod method, HttpEntity<?> entity) throws Exception {
    long started = System.nanoTime();
    int status = 0;
    log.info("wechat_call_started operation={}", operation);
    try {
      ResponseEntity<String> response = rest.exchange(url, method, entity, String.class);
      status = response.getStatusCode().value();
      JsonNode result = mapper.readTree(response.getBody());
      if (result == null || !result.isObject()) {
        log.warn("wechat_response_invalid operation={} http_status={} reason=non_object_response", operation, status);
        throw new IllegalStateException("invalid WeChat response");
      }
      long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
      int errorCode = result.path("errcode").asInt(0);
      if (errorCode != 0) {
        // Raw errmsg may echo credentials. The numeric WeChat code and rid identify the failure safely.
        log.warn("wechat_call_rejected operation={} http_status={} wechat_errcode={} rid={} elapsed_ms={}",
          operation, status, errorCode, DiagnosticLog.label(result.path("rid").asText()), elapsed);
      } else {
        log.info("wechat_call_completed operation={} http_status={} elapsed_ms={}", operation, status, elapsed);
      }
      return result;
    } catch (Exception error) {
      if (error instanceof RestClientResponseException responseError) status = responseError.getStatusCode().value();
      log.error("wechat_call_failed operation={} http_status={} elapsed_ms={} exception={}",
        operation, status, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started), DiagnosticLog.exceptionDetails(error));
      throw error;
    }
  }

  public static String normalizePhone(String raw) {
    if (raw == null) return null;
    String s = raw.trim();
    String digits = s.replaceAll("[^0-9]", "");
    if (s.matches("^1[0-9]{10}$")) return s;
    if (s.matches("^\\+?86[\\s-]*1[0-9]{10}[\\s-]*$") && digits.length() == 13) return digits.substring(2);
    if (s.matches("^1[0-9]{10}[\\s-]*$")) return digits;
    return s;
  }
}
