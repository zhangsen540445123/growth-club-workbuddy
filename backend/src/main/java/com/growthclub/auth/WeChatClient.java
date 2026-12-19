package com.growthclub.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.growthclub.common.ApiException;
import com.growthclub.config.AppProperties;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.Map;

@Component
public class WeChatClient {
  private final AppProperties props;
  private final RestTemplate rest = new RestTemplate();
  private final ObjectMapper mapper;
  private final Cache<String, String> accessTokenCache = Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(100)).build();

  public WeChatClient(AppProperties props, ObjectMapper mapper) {
    this.props = props;
    this.mapper = mapper;
  }

  public record Session(String openid, String unionid) {}

  public Session exchangeCode(String code) {
    if (code == null || code.isBlank()) throw ApiException.badRequest("invalid_input", "缺少微信登录 code");
    if (props.wechat().mockCodeEnabled() && code.startsWith("mock-openid:")) {
      return new Session(code.substring("mock-openid:".length()), null);
    }
    String appId = props.wechat().appId();
    String secret = props.wechat().appSecret();
    if (appId == null || appId.isBlank() || secret == null || secret.isBlank()) {
      throw ApiException.badRequest("wechat_not_configured", "微信登录尚未配置，请配置 WX_APPID 和 WX_APP_SECRET。");
    }
    String url = "https://api.weixin.qq.com/sns/jscode2session?appid=" + appId +
      "&secret=" + secret + "&js_code=" + code + "&grant_type=authorization_code";
    try {
      ResponseEntity<String> response = rest.getForEntity(url, String.class);
      JsonNode n = mapper.readTree(response.getBody());
      if (n.has("errcode") && n.path("errcode").asInt() != 0) {
        throw ApiException.badRequest("wechat_login_failed", "微信登录失败：" + n.path("errmsg").asText());
      }
      String openid = n.path("openid").asText(null);
      if (openid == null || openid.isBlank()) throw ApiException.badRequest("wechat_login_failed", "微信登录失败：未返回 openid");
      return new Session(openid, n.path("unionid").asText(null));
    } catch (ApiException e) { throw e; }
    catch (Exception e) { throw ApiException.badRequest("wechat_login_failed", "微信登录失败，请稍后重试。"); }
  }

  public String getPhoneNumber(String code) {
    if (code == null || code.isBlank()) throw ApiException.badRequest("invalid_input", "缺少手机号授权 code");
    if (props.wechat().mockCodeEnabled() && code.startsWith("mock-phone:")) {
      return normalizePhone(code.substring("mock-phone:".length()));
    }
    String appId = props.wechat().appId();
    String secret = props.wechat().appSecret();
    if (appId == null || appId.isBlank() || secret == null || secret.isBlank()) {
      throw ApiException.badRequest("wechat_not_configured", "微信登录尚未配置，请配置 WX_APPID 和 WX_APP_SECRET。");
    }
    try {
      String token = getAccessToken(appId, secret);
      HttpHeaders headers = new HttpHeaders();
      headers.setContentType(MediaType.APPLICATION_JSON);
      ResponseEntity<String> response = rest.exchange(
        "https://api.weixin.qq.com/wxa/business/getuserphonenumber?access_token=" + token,
        HttpMethod.POST, new HttpEntity<>(Map.of("code", code), headers), String.class);
      JsonNode n = mapper.readTree(response.getBody());
      if (n.path("errcode").asInt(-1) != 0) {
        throw ApiException.badRequest("wechat_phone_failed", "获取手机号失败：" + n.path("errmsg").asText());
      }
      String phone = n.path("phone_info").path("purePhoneNumber").asText(null);
      if (phone == null || phone.isBlank()) throw ApiException.badRequest("wechat_phone_failed", "获取手机号失败");
      return normalizePhone(phone);
    } catch (ApiException e) { throw e; }
    catch (Exception e) { throw ApiException.badRequest("wechat_phone_failed", "获取手机号失败，请稍后重试。"); }
  }

  private String getAccessToken(String appId, String secret) {
    String cached = accessTokenCache.getIfPresent(appId);
    if (cached != null) return cached;
    try {
      HttpHeaders headers = new HttpHeaders();
      headers.setContentType(MediaType.APPLICATION_JSON);
      Map<String,Object> body = Map.of("grant_type","client_credential","appid",appId,"secret",secret);
      ResponseEntity<String> response = rest.exchange("https://api.weixin.qq.com/cgi-bin/stable_token",
        HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
      JsonNode n = mapper.readTree(response.getBody());
      String token = n.path("access_token").asText(null);
      if (token == null || token.isBlank()) throw new IllegalStateException("missing access token");
      accessTokenCache.put(appId, token);
      return token;
    } catch (Exception e) { throw new IllegalStateException("Cannot get WeChat access token", e); }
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
