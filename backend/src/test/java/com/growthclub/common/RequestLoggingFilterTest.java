package com.growthclub.common;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RequestLoggingFilterTest {
  private final ListAppender<ILoggingEvent> events = new ListAppender<>() {
    @Override protected void append(ILoggingEvent event) {
      event.prepareForDeferredProcessing();
      super.append(event);
    }
  };
  private final List<Logger> loggers = List.of(
    (Logger) LoggerFactory.getLogger(RequestLoggingFilter.class),
    (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class));
  private MockMvc mvc;

  @BeforeEach void setUp() {
    events.start();
    loggers.forEach(logger -> logger.addAppender(events));
    mvc = MockMvcBuilders.standaloneSetup(new Endpoints())
      .setControllerAdvice(new GlobalExceptionHandler())
      .addFilters(new RequestLoggingFilter()).build();
  }

  @AfterEach void tearDown() {
    loggers.forEach(logger -> logger.detachAppender(events));
    events.stop();
    MDC.remove("requestId");
  }

  @Test void logsRouteTemplateAndCorrelatesWithoutLoggingSensitiveInputs() throws Exception {
    MDC.put("requestId", "previous-context");
    String id = mvc.perform(get("/test/item/private-person-value")
        .queryParam("phone", "13800138000")
        .queryParam("access_token", "query-private-token")
        .header("Authorization", "Bearer header-private-token")
        .header("X-Request-ID", "untrusted-incoming-id"))
      .andExpect(status().isOk()).andExpect(content().string("ok"))
      .andExpect(header().string("X-Request-ID", org.hamcrest.Matchers.matchesPattern("[a-f0-9]{32}")))
      .andReturn().getResponse().getHeader("X-Request-ID");
    assertEquals("previous-context", MDC.get("requestId"));
    assertTrue(messages().contains("route=/test/item/{value} status=200"));
    assertTrue(events.list.stream().allMatch(event -> id.equals(event.getMDCPropertyMap().get("requestId"))));
    for (String secret : List.of("13800138000", "query-private-token", "header-private-token", "private-person-value", "untrusted-incoming-id")) {
      assertFalse(messages().contains(secret));
    }
  }

  @Test void logsBusinessErrorAndKeepsTheResponseUnchanged() throws Exception {
    mvc.perform(post("/test/reject").contentType(MediaType.APPLICATION_JSON)
        .content("{\"phoneCode\":\"private-code\",\"password\":\"private-password\"}"))
      .andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.code").value(400))
      .andExpect(jsonPath("$.message").value("Existing response message"))
      .andExpect(jsonPath("$.errorCode").value("known_failure"));
    assertTrue(messages().contains("error_code=known_failure"));
    assertTrue(messages().contains("status=400"));
    assertTrue(events.list.stream().anyMatch(event -> event.getLevel().toString().equals("WARN")));
    assertFalse(messages().contains("private-code"));
    assertFalse(messages().contains("private-password"));
    assertNull(MDC.get("requestId"));
  }

  @Test void logsExceptionTypesAndFramesWithoutExceptionMessages() throws Exception {
    mvc.perform(get("/test/fail")).andExpect(status().isInternalServerError())
      .andExpect(jsonPath("$.errorCode").value("internal_error"));
    assertTrue(messages().contains("java.lang.IllegalStateException"));
    assertTrue(messages().contains("java.net.SocketTimeoutException"));
    assertTrue(messages().contains("error_code=internal_error"));
    assertFalse(messages().contains("message-private-token"));
    assertFalse(messages().contains("nested-private-token"));
  }

  @Test void leavesDownloadBytesUnchanged() throws Exception {
    mvc.perform(get("/test/download")).andExpect(status().isOk())
      .andExpect(content().bytes(new byte[]{0, 1, 2, -1}));
    assertTrue(messages().contains("route=/test/download status=200"));
  }

  @Test void leavesJsonAndMultipartBodiesReadableWithoutLoggingThem() throws Exception {
    mvc.perform(post("/test/echo").contentType(MediaType.APPLICATION_JSON)
        .content("{\"value\":\"private-json-content\"}"))
      .andExpect(status().isOk()).andExpect(content().string("private-json-content"));
    mvc.perform(multipart("/test/upload").file(new MockMultipartFile("file", "private-filename.txt",
        "text/plain", "private-upload-content".getBytes(java.nio.charset.StandardCharsets.UTF_8))))
      .andExpect(status().isOk()).andExpect(content().string("22"));
    assertFalse(messages().contains("private-json-content"));
    assertFalse(messages().contains("private-upload-content"));
    assertFalse(messages().contains("private-filename"));
  }

  @Test void logsUnmatchedRequestsWithoutRawPaths() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/private-unmatched-identity");
    MockHttpServletResponse response = new MockHttpServletResponse();
    new RequestLoggingFilter().doFilter(request, response, (req, res) ->
      ((jakarta.servlet.http.HttpServletResponse) res).setStatus(404));
    assertEquals(404, response.getStatus());
    assertTrue(messages().contains("route=unmatched status=404"));
    assertFalse(messages().contains("private-unmatched-identity"));
  }

  private String messages() {
    return String.join("\n", events.list.stream().map(ILoggingEvent::getFormattedMessage).toList());
  }

  @RestController
  static class Endpoints {
    record Payload(String value) {}
    @GetMapping("/test/item/{value}") String ok() { return "ok"; }
    @PostMapping("/test/echo") String echo(@RequestBody Payload payload) { return payload.value(); }
    @PostMapping("/test/upload") String upload(@RequestParam("file") MultipartFile file) {
      return Long.toString(file.getSize());
    }
    @PostMapping("/test/reject") String reject() {
      throw ApiException.badRequest("known_failure", "Existing response message");
    }
    @GetMapping("/test/fail") String fail() {
      throw new IllegalStateException("access_token=message-private-token",
        new java.net.SocketTimeoutException("secret=nested-private-token"));
    }
    @GetMapping("/test/download") byte[] download() { return new byte[]{0, 1, 2, -1}; }
  }
}
