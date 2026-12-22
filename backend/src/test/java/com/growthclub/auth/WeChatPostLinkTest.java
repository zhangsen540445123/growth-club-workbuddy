package com.growthclub.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiException;
import com.growthclub.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class WeChatPostLinkTest {
  final RestTemplate rest=new RestTemplate();
  final MockRestServiceServer server=MockRestServiceServer.bindTo(rest).build();
  final WeChatClient client=new WeChatClient(new AppProperties(null,null,new AppProperties.Wechat("fixture-app","fixture-secret"),null,null),new ObjectMapper(),rest);
  void token(){server.expect(requestTo("https://api.weixin.qq.com/cgi-bin/stable_token")).andRespond(withSuccess("{\"access_token\":\"fixture-token\"}",MediaType.APPLICATION_JSON));}

  @Test void linksKeepOnlyPostLocatorAndVersionAndAreCached(){
    token();
    server.expect(requestTo("https://api.weixin.qq.com/wxa/generate_urllink?access_token=fixture-token"))
      .andExpect(method(HttpMethod.POST))
      .andExpect(content().json("{\"path\":\"pages/index/index\",\"query\":\"post=42\",\"env_version\":\"trial\",\"is_expire\":true,\"expire_type\":1,\"expire_interval\":30}",true))
      .andRespond(withSuccess("{\"errcode\":0,\"url_link\":\"https://wxaurl.cn/fixture\"}",MediaType.APPLICATION_JSON));
    assertEquals("https://wxaurl.cn/fixture",client.getPostLink(42,"trial"));
    assertEquals("https://wxaurl.cn/fixture",client.getPostLink(42,"trial"));server.verify();
  }

  @Test void upstreamFailureDoesNotReturnOrCacheAnUnusableLink(){
    token();
    server.expect(requestTo("https://api.weixin.qq.com/wxa/generate_urllink?access_token=fixture-token"))
      .andRespond(withSuccess("{\"errcode\":40013,\"errmsg\":\"upstream error\"}",MediaType.APPLICATION_JSON));
    assertEquals("wechat_link_failed",assertThrows(ApiException.class,()->client.getPostLink(42,"release")).getErrorCode());server.verify();
  }

  @Test void unsupportedVersionsNeverCallWeChat(){
    assertThrows(ApiException.class,()->client.getPostLink(42,"arbitrary"));
    assertThrows(ApiException.class,()->client.getPostLink(0,"release"));server.verify();
  }
}
