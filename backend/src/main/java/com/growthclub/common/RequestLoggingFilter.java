package com.growthclub.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RequestLoggingFilter extends OncePerRequestFilter {
  public static final String REQUEST_ID_HEADER = "X-Request-ID";
  public static final String ERROR_CODE_ATTRIBUTE = RequestLoggingFilter.class.getName() + ".errorCode";
  private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String previous = MDC.get("requestId");
    String requestId = UUID.randomUUID().toString().replace("-", "");
    MDC.put("requestId", requestId);
    response.setHeader(REQUEST_ID_HEADER, requestId);
    long started = System.nanoTime();
    boolean failed = false;
    log.info("request_started method={} route={}", DiagnosticLog.label(request.getMethod()), route(request));
    try {
      chain.doFilter(request, response);
    } catch (IOException | ServletException | RuntimeException error) {
      failed = true;
      request.setAttribute(ERROR_CODE_ATTRIBUTE, "unhandled_error");
      log.error("request_unhandled exception={}", DiagnosticLog.exceptionDetails(error));
      throw error;
    } finally {
      try {
        int status = failed ? 500 : response.getStatus();
        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        Object errorCode = request.getAttribute(ERROR_CODE_ATTRIBUTE);
        String message = "request_completed method={} route={} status={} elapsed_ms={} error_code={}";
        Object[] values = {DiagnosticLog.label(request.getMethod()), route(request), status, elapsed,
          errorCode == null ? "none" : DiagnosticLog.label(String.valueOf(errorCode))};
        if (status >= 500) log.error(message, values);
        else if (status >= 400) log.warn(message, values);
        else log.info(message, values);
      } finally {
        if (previous == null) MDC.remove("requestId");
        else MDC.put("requestId", previous);
      }
    }
  }

  private static String route(HttpServletRequest request) {
    Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
    if (pattern != null) return request.getContextPath() + pattern;
    // Before routing (including security rejections), do not log arbitrary user-controlled path segments.
    String path = request.getRequestURI().substring(request.getContextPath().length());
    for (String group : new String[]{"/auth", "/admin", "/member", "/files", "/actuator", "/media"}) {
      if (path.equals(group) || path.startsWith(group + "/")) return request.getContextPath() + group + "/*";
    }
    return "unmatched";
  }
}
