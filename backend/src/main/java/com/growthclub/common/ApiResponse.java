package com.growthclub.common;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(int code, String message, String errorCode, T data) {
  public static <T> ApiResponse<T> success(T data) {
    return new ApiResponse<>(200, "success", null, data);
  }
  public static ApiResponse<Void> success() {
    return new ApiResponse<>(200, "success", null, null);
  }
  public static <T> ApiResponse<T> error(int code, String message) {
    return new ApiResponse<>(code, message, null, null);
  }
  public static <T> ApiResponse<T> error(int code, String message, String errorCode) {
    return new ApiResponse<>(code, message, errorCode, null);
  }
}
