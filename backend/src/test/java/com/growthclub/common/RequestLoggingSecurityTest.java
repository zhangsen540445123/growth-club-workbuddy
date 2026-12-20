package com.growthclub.common;

import com.growthclub.config.SecurityConfig;
import com.growthclub.security.JwtAuthenticationFilter;
import com.growthclub.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = RequestLoggingFilterTest.Endpoints.class)
@ContextConfiguration(classes = SecurityConfig.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, RequestLoggingFilter.class})
@ExtendWith(OutputCaptureExtension.class)
class RequestLoggingSecurityTest {
  @Autowired MockMvc mvc;
  @MockitoBean JwtService jwtService;
  @MockitoBean com.growthclub.security.CurrentIdentityResolver identities;

  @Test void logsUnauthenticatedRejection(CapturedOutput output) throws Exception {
    mvc.perform(get("/member/state")).andExpect(status().isUnauthorized())
      .andExpect(header().exists(RequestLoggingFilter.REQUEST_ID_HEADER))
      .andExpect(jsonPath("$.errorCode").value("login_required"));
    assertTrue(output.getOut().contains("route=/member/* status=401"));
    assertTrue(output.getOut().contains("error_code=login_required"));
  }

  @Test void logsForbiddenRejection(CapturedOutput output) throws Exception {
    mvc.perform(get("/admin/state").with(user("member").roles("MEMBER")))
      .andExpect(status().isForbidden())
      .andExpect(header().exists(RequestLoggingFilter.REQUEST_ID_HEADER))
      .andExpect(jsonPath("$.errorCode").value("forbidden"));
    assertTrue(output.getOut().contains("route=/admin/* status=403"));
    assertTrue(output.getOut().contains("error_code=forbidden"));
  }
}
