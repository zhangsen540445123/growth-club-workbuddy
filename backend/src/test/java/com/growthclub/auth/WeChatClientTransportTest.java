package com.growthclub.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.config.AppProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class WeChatClientTransportTest {
  record Request(String path, String transferEncoding, String contentLength, byte[] body) {}

  @Test void defaultClientSendsJsonPostsWithExactContentLength() throws Exception {
    LinkedBlockingQueue<Request> received = new LinkedBlockingQueue<>();
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", exchange -> {
      byte[] body = exchange.getRequestBody().readAllBytes();
      String transferEncoding = exchange.getRequestHeaders().getFirst("Transfer-Encoding");
      String contentLength = exchange.getRequestHeaders().getFirst("Content-Length");
      received.add(new Request(exchange.getRequestURI().getPath(), transferEncoding, contentLength, body));
      byte[] response = "{\"errcode\":0}".getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().set("Content-Type", "application/json");
      // Match the observed upstream behavior: streaming chunks are rejected before JSON processing.
      exchange.sendResponseHeaders(transferEncoding == null && contentLength != null ? 200 : 412, response.length);
      try (var output = exchange.getResponseBody()) { output.write(response); }
      exchange.close();
    });
    server.start();
    try {
      ObjectMapper mapper = new ObjectMapper();
      WeChatClient client = new WeChatClient(new AppProperties(null, null,
        new AppProperties.Wechat("test-app", "test-secret"), null, null), mapper);
      RestTemplate transport = (RestTemplate) ReflectionTestUtils.getField(client, "rest");
      assertNotNull(transport);
      HttpHeaders headers = new HttpHeaders();
      headers.setContentType(MediaType.APPLICATION_JSON);
      Map<String, Map<String, String>> payloads = Map.of(
        "/cgi-bin/stable_token", Map.of("grant_type", "client_credential", "appid", "test-app", "secret", "test-secret"),
        "/wxa/business/getuserphonenumber", Map.of("code", "test-code"));
      for (var entry : payloads.entrySet()) {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + entry.getKey();
        assertEquals(200, transport.exchange(url, HttpMethod.POST,
          new HttpEntity<>(entry.getValue(), headers), String.class).getStatusCode().value());
        Request request = received.poll(3, TimeUnit.SECONDS);
        assertNotNull(request);
        assertEquals(entry.getKey(), request.path());
        assertNull(request.transferEncoding());
        assertEquals(Integer.toString(request.body().length), request.contentLength());
        assertEquals(mapper.valueToTree(entry.getValue()), mapper.readTree(request.body()));
      }
    } finally {
      server.stop(0);
    }
  }
}
