package com.growthclub.common;

import jakarta.validation.ConstraintViolationException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

@RestControllerAdvice
public class GlobalExceptionHandler {
  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(ApiException.class)
  public ResponseEntity<ApiResponse<Void>> api(ApiException e, HttpServletRequest request) {
    rejected(request, e.getStatus(), e.getErrorCode(), e);
    return ResponseEntity.status(e.getStatus())
      .body(ApiResponse.error(e.getStatus(), e.getMessage(), e.getErrorCode()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiResponse<Void>> validation(MethodArgumentNotValidException e, HttpServletRequest request) {
    rejected(request, 400, "invalid_input", e);
    String msg = e.getBindingResult().getFieldErrors().stream().findFirst()
      .map(x -> x.getDefaultMessage()).orElse(ErrorMessages.of("invalid_input"));
    return ResponseEntity.badRequest().body(ApiResponse.error(400, msg, "invalid_input"));
  }

  @ExceptionHandler(ConstraintViolationException.class)
  public ResponseEntity<ApiResponse<Void>> constraint(ConstraintViolationException e, HttpServletRequest request) {
    rejected(request, 400, "invalid_input", e);
    return ResponseEntity.badRequest().body(ApiResponse.error(400, "填写内容有误，请检查后重试。", "invalid_input"));
  }

  @ExceptionHandler(DuplicateKeyException.class)
  public ResponseEntity<ApiResponse<Void>> duplicate(DuplicateKeyException e, HttpServletRequest request) {
    rejected(request, 400, "duplicate", e);
    return ResponseEntity.badRequest().body(ApiResponse.error(400, "这条记录已经存在，请勿重复提交。", "duplicate"));
  }

  @ExceptionHandler({TypeMismatchException.class, HttpMessageNotReadableException.class})
  public ResponseEntity<ApiResponse<Void>> malformed(Exception e, HttpServletRequest request) {
    rejected(request, 400, "invalid_input", e);
    return ResponseEntity.badRequest()
      .body(ApiResponse.error(400, ErrorMessages.of("invalid_input"), "invalid_input"));
  }

  @ExceptionHandler(AsyncRequestNotUsableException.class)
  public void responseUnavailable(AsyncRequestNotUsableException e, HttpServletRequest request) {
    request.setAttribute(RequestLoggingFilter.ERROR_CODE_ATTRIBUTE, "response_unavailable");
    log.warn("response_unavailable exception_type={}", e.getClass().getName());
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiResponse<Void>> generic(Exception e, HttpServletRequest request) {
    if (e instanceof ErrorResponse error && error.getStatusCode().is4xxClientError()) {
      int status = error.getStatusCode().value();
      String code = switch (status) {
        case 404 -> "not_found";
        case 405 -> "method_not_allowed";
        case 415 -> "unsupported_media_type";
        default -> "invalid_input";
      };
      rejected(request, status, code, e);
      return ResponseEntity.status(status).headers(error.getHeaders())
        .body(ApiResponse.error(status, ErrorMessages.of(code), code));
    }
    request.setAttribute(RequestLoggingFilter.ERROR_CODE_ATTRIBUTE, "internal_error");
    log.error("request_failed error_code=internal_error exception={}", DiagnosticLog.exceptionDetails(e));
    return ResponseEntity.internalServerError().body(ApiResponse.error(500, "服务暂时不可用，请稍后重试。", "internal_error"));
  }

  private void rejected(HttpServletRequest request, int status, String errorCode, Exception error) {
    request.setAttribute(RequestLoggingFilter.ERROR_CODE_ATTRIBUTE, errorCode);
    String message = "request_rejected status={} error_code={} exception_type={}";
    if (status >= 500) log.error(message, status, DiagnosticLog.label(errorCode), error.getClass().getName());
    else log.warn(message, status, DiagnosticLog.label(errorCode), error.getClass().getName());
  }
}
