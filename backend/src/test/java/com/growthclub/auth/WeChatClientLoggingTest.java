package com.growthclub.auth;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiException;
import com.growthclub.config.AppProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class WeChatClientLoggingTest {
  private static final String TOKEN_URL = "https://api.weixin.qq.com/cgi-bin/stable_token";
  private static final String PHONE_URL = "https://api.weixin.qq.com/wxa/business/getuserphonenumber?access_token=private-access-token";
  private final Logger logger = (Logger) LoggerFactory.getLogger(WeChatClient.class);
  private final ListAppender<ILoggingEvent> events = new ListAppender<>();
  private MockRestServiceServer server;
  private WeChatClient client;

  @BeforeEach void setUp() {
    RestTemplate rest = new RestTemplate();
    server = MockRestServiceServer.createServer(rest);
    client = new WeChatClient(new AppProperties(null, null,
      new AppProperties.Wechat("test-app-id", "private-app-secret"), null, null), new ObjectMapper(), rest);
    events.start();
    logger.addAppender(events);
  }

  @AfterEach void tearDown() {
    logger.detachAppender(events);
    events.stop();
    server.verify();
  }

  @Test void logsTokenRejectionWithoutRawErrorOrCredentials() {
    server.expect(once(), requestTo(TOKEN_URL)).andRespond(withSuccess(
      "{\"errcode\":40164,\"errmsg\":\"invalid ip secret=private-app-secret\",\"rid\":\"test-rid\"}", MediaType.APPLICATION_JSON));
    ApiException error = assertThrows(ApiException.class, () -> client.getPhoneNumber("private-phone-code"));
    assertEquals("wechat_phone_failed", error.getErrorCode());
    assertEquals("获取手机号失败，请稍后重试。", error.getMessage());
    assertTrue(messages().contains("operation=stable_token http_status=200 wechat_errcode=40164 rid=test-rid"));
    assertSecretsAbsent();
  }

  @Test void logsPhoneRejectionAndPreservesExistingApiError() {
    tokenSuccess();
    server.expect(once(), requestTo(PHONE_URL)).andRespond(withSuccess(
      "{\"errcode\":40029,\"errmsg\":\"invalid code\"}", MediaType.APPLICATION_JSON));
    ApiException error = assertThrows(ApiException.class, () -> client.getPhoneNumber("private-phone-code"));
    assertEquals("获取手机号失败：invalid code", error.getMessage());
    assertTrue(messages().contains("operation=phone http_status=200 wechat_errcode=40029"));
    assertSecretsAbsent();
  }

  @Test void logsHttpErrorWithoutSensitiveResponseBody() {
    tokenSuccess();
    server.expect(once(), requestTo(PHONE_URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY)
      .body("access_token=private-access-token phone=13800138000").contentType(MediaType.TEXT_PLAIN));
    assertThrows(ApiException.class, () -> client.getPhoneNumber("private-phone-code"));
    assertTrue(messages().contains("operation=phone http_status=502"));
    assertTrue(messages().contains("HttpServerErrorException"));
    assertSecretsAbsent();
  }

  @Test void logsTransportFailureWithoutSensitiveExceptionMessage() {
    server.expect(once(), requestTo(TOKEN_URL)).andRespond(withException(
      new java.net.SocketTimeoutException("secret=private-app-secret")));
    assertThrows(ApiException.class, () -> client.getPhoneNumber("private-phone-code"));
    assertTrue(messages().contains("operation=stable_token http_status=0"));
    assertTrue(messages().contains("SocketTimeoutException"));
    assertSecretsAbsent();
  }

  @Test void preservesSuccessfulPhoneLookupAndTokenCache() {
    tokenSuccess();
    server.expect(org.springframework.test.web.client.ExpectedCount.twice(), requestTo(PHONE_URL))
      .andRespond(withSuccess("{\"errcode\":0,\"phone_info\":{\"purePhoneNumber\":\"13800138000\"}}", MediaType.APPLICATION_JSON));
    assertEquals("13800138000", client.getPhoneNumber("private-phone-code"));
    assertEquals("13800138000", client.getPhoneNumber("private-phone-code"));
    assertTrue(messages().contains("wechat_token_cache result=hit"));
    assertTrue(messages().contains("wechat_call_completed operation=phone"));
    assertSecretsAbsent();
  }

  @Test void logsInvalidJsonWithoutLoggingPayload() {
    server.expect(once(), requestTo(TOKEN_URL)).andRespond(withSuccess(
      "{invalid-private-payload", MediaType.APPLICATION_JSON));
    assertThrows(ApiException.class, () -> client.getPhoneNumber("private-phone-code"));
    assertTrue(messages().contains("JsonParseException"));
    assertFalse(messages().contains("invalid-private-payload"));
    assertSecretsAbsent();
  }

  @Test void preservesSuccessfulWechatLoginWithoutLoggingIdentity() {
    server.expect(once(), requestTo("https://api.weixin.qq.com/sns/jscode2session?appid=test-app-id&secret=private-app-secret&js_code=private-login-code&grant_type=authorization_code"))
      .andRespond(withSuccess("{\"openid\":\"private-openid\",\"unionid\":\"private-unionid\"}", MediaType.APPLICATION_JSON));
    WeChatClient.Session session = client.exchangeCode("private-login-code");
    assertEquals("private-openid", session.openid());
    assertEquals("private-unionid", session.unionid());
    assertTrue(messages().contains("wechat_call_completed operation=login http_status=200"));
    assertFalse(messages().contains("private-login-code"));
    assertFalse(messages().contains("private-openid"));
    assertFalse(messages().contains("private-unionid"));
    assertSecretsAbsent();
  }

  @Test void logsMissingConfigurationWithoutChangingItsErrorCode() {
    WeChatClient unconfigured = new WeChatClient(new AppProperties(null, null,
      new AppProperties.Wechat("test-app-id", ""), null, null), new ObjectMapper());
    ApiException error = assertThrows(ApiException.class, () -> unconfigured.getPhoneNumber("private-phone-code"));
    assertEquals("wechat_not_configured", error.getErrorCode());
    assertTrue(messages().contains("app_id_present=true app_secret_present=false"));
    assertSecretsAbsent();
  }

  private void tokenSuccess() {
    server.expect(once(), requestTo(TOKEN_URL)).andRespond(withSuccess(
      "{\"access_token\":\"private-access-token\",\"expires_in\":7200}", MediaType.APPLICATION_JSON));
  }

  private String messages() {
    return String.join("\n", events.list.stream().map(ILoggingEvent::getFormattedMessage).toList());
  }

  private void assertSecretsAbsent() {
    for (String secret : new String[]{"private-access-token", "private-app-secret", "private-phone-code", "13800138000"}) {
      assertFalse(messages().contains(secret));
    }
  }
}
