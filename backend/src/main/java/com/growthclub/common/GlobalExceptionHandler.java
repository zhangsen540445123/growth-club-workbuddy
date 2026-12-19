package com.growthclub.common;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(ApiException.class)
  public ResponseEntity<ApiResponse<Void>> api(ApiException e) {
    return ResponseEntity.status(e.getStatus())
      .body(ApiResponse.error(e.getStatus(), e.getMessage(), e.getErrorCode()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiResponse<Void>> validation(MethodArgumentNotValidException e) {
    String msg = e.getBindingResult().getFieldErrors().stream().findFirst()
      .map(x -> x.getDefaultMessage()).orElse(ErrorMessages.of("invalid_input"));
    return ResponseEntity.badRequest().body(ApiResponse.error(400, msg, "invalid_input"));
  }

  @ExceptionHandler(ConstraintViolationException.class)
  public ResponseEntity<ApiResponse<Void>> constraint(ConstraintViolationException e) {
    return ResponseEntity.badRequest().body(ApiResponse.error(400, "填写内容有误，请检查后重试。", "invalid_input"));
  }

  @ExceptionHandler(DuplicateKeyException.class)
  public ResponseEntity<ApiResponse<Void>> duplicate(DuplicateKeyException e) {
    return ResponseEntity.badRequest().body(ApiResponse.error(400, "这条记录已经存在，请勿重复提交。", "duplicate"));
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiResponse<Void>> generic(Exception e) {
    log.error("Unhandled request error", e);
    return ResponseEntity.internalServerError().body(ApiResponse.error(500, "服务暂时不可用，请稍后重试。", "internal_error"));
  }
}
