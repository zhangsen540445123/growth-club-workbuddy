package com.growthclub.common;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.growthclub.admin.AdminController;
import com.growthclub.service.AdminService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GlobalExceptionHandlerTest {
  private final AdminService admin = mock(AdminService.class);
  private final Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
  private final ListAppender<ILoggingEvent> events = new ListAppender<>();
  private MockMvc mvc;

  @BeforeEach void setUp() {
    events.start();
    logger.addAppender(events);
    mvc = MockMvcBuilders.standaloneSetup(new Endpoints(), new AdminController(admin,null))
      .setControllerAdvice(new GlobalExceptionHandler())
      .addFilters(new RequestLoggingFilter()).build();
  }

  @AfterEach void tearDown() {
    logger.detachAppender(events);
    events.stop();
  }

  @Test void invalidQueryAndPathNumbersReturnInputErrors() throws Exception {
    mvc.perform(get("/test/query").param("page", "private-invalid-number"))
      .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("invalid_input"))
      .andExpect(header().exists("X-Request-ID"));
    mvc.perform(get("/test/item/private-invalid-number"))
      .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
    assertNoSensitiveDetails();
  }

  @Test void malformedOrWrongShapeJsonReturnsInputError() throws Exception {
    for (String body : new String[]{"{\"private-password\":", "[]", "{\"id\":\"private-invalid-number\"}"}) {
      mvc.perform(post("/test/payload").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("invalid_input"))
        .andExpect(jsonPath("$.message").value(ErrorMessages.of("invalid_input")));
    }
    assertNoSensitiveDetails();
  }

  @Test void missingBodyOrRequiredParameterReturnsInputError() throws Exception {
    mvc.perform(post("/test/payload").contentType(MediaType.APPLICATION_JSON))
      .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(400));
    mvc.perform(get("/test/query"))
      .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("invalid_input"));
  }

  @Test void unsupportedMethodPreservesAllowHeader() throws Exception {
    mvc.perform(post("/test/query"))
      .andExpect(status().isMethodNotAllowed())
      .andExpect(header().string("Allow", containsString("GET")))
      .andExpect(jsonPath("$.errorCode").value("method_not_allowed"));
  }

  @Test void unsupportedContentTypeRemainsClientError() throws Exception {
    mvc.perform(post("/test/payload").contentType(MediaType.TEXT_PLAIN).content("private-password"))
      .andExpect(status().isUnsupportedMediaType())
      .andExpect(jsonPath("$.errorCode").value("unsupported_media_type"));
    assertNoSensitiveDetails();
  }

  @Test void missingResourceKeepsNotFoundWithoutExposingItsPath() throws Exception {
    mvc.perform(get("/test/missing"))
      .andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("not_found"))
      .andExpect(jsonPath("$.message").value(ErrorMessages.of("not_found")));
    assertNoSensitiveDetails();
  }

  @Test void adminJsonNumberParsingRejectsInputBeforeCallingService() throws Exception {
    mvc.perform(post("/admin/logs/query").contentType(MediaType.APPLICATION_JSON)
        .content("{\"page\":\"private-invalid-number\"}"))
      .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("invalid_input"));
    verifyNoInteractions(admin);
    assertNoSensitiveDetails();
  }

  @Test void internalNumberParsingFailureRemainsServerError() throws Exception {
    mvc.perform(get("/test/internal-failure"))
      .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.errorCode").value("internal_error"));
    assertNoSensitiveDetails();
  }

  @Test void unusableResponseDoesNotAttemptAnotherBodyOrReportInternalFailure() throws Exception {
    var result = mvc.perform(get("/test/response-unavailable"))
      .andExpect(content().string("")).andReturn();
    assertEquals("response_unavailable", result.getRequest().getAttribute(RequestLoggingFilter.ERROR_CODE_ATTRIBUTE));
    assertTrue(events.list.stream().anyMatch(e -> e.getFormattedMessage().contains("response_unavailable")));
    assertFalse(events.list.stream().anyMatch(e -> e.getLevel().isGreaterOrEqual(ch.qos.logback.classic.Level.ERROR)));
    assertNoSensitiveDetails();
  }

  @Test void unusableResponsePreservesCommittedStatusAndContent() throws Exception {
    var result = mvc.perform(get("/test/response-committed"))
      .andExpect(status().isPartialContent()).andExpect(content().string("partial"))
      .andReturn();
    assertEquals("response_unavailable", result.getRequest().getAttribute(RequestLoggingFilter.ERROR_CODE_ATTRIBUTE));
    assertFalse(events.list.stream().anyMatch(e -> e.getLevel().isGreaterOrEqual(ch.qos.logback.classic.Level.ERROR)));
    assertNoSensitiveDetails();
  }

  @Test void validBindingStillReachesTheEndpoint() throws Exception {
    mvc.perform(get("/test/query").param("page", "2"))
      .andExpect(status().isOk()).andExpect(content().string("2"));
    mvc.perform(post("/test/payload").contentType(MediaType.APPLICATION_JSON).content("{\"id\":7}"))
      .andExpect(status().isOk()).andExpect(content().string("7"));
  }

  private void assertNoSensitiveDetails() {
    String messages = String.join("\n", events.list.stream().map(ILoggingEvent::getFormattedMessage).toList());
    for (String value : new String[]{"private-password", "private-invalid-number", "private-missing-path"}) {
      assertFalse(messages.contains(value));
    }
  }

  @RestController static class Endpoints {
    record Payload(long id) {}
    @GetMapping("/test/query") String query(@RequestParam int page) { return Integer.toString(page); }
    @GetMapping("/test/item/{id}") String item(@PathVariable long id) { return Long.toString(id); }
    @PostMapping("/test/payload") String payload(@RequestBody Payload body) { return Long.toString(body.id()); }
    @GetMapping("/test/missing") void missing() throws NoResourceFoundException {
      throw new NoResourceFoundException(HttpMethod.GET, "private-missing-path");
    }
    @GetMapping("/test/internal-failure") void internalFailure() {
      throw new NumberFormatException("private-invalid-number");
    }
    @GetMapping("/test/response-unavailable") void responseUnavailable() throws AsyncRequestNotUsableException {
      throw new AsyncRequestNotUsableException("private-password");
    }
    @GetMapping("/test/response-committed") void responseCommitted(jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
      response.setStatus(206);
      response.getWriter().write("partial");
      response.flushBuffer();
      throw new AsyncRequestNotUsableException("private-password");
    }
  }
}
