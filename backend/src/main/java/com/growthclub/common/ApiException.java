package com.growthclub.common;

public class ApiException extends RuntimeException {
  private final int status;
  private final String errorCode;
  public ApiException(int status, String errorCode, String message) {
    super(message);
    this.status = status;
    this.errorCode = errorCode;
  }
  public static ApiException badRequest(String code, String message) { return new ApiException(400, code, message); }
  public static ApiException unauthorized(String code, String message) { return new ApiException(401, code, message); }
  public static ApiException forbidden(String code, String message) { return new ApiException(403, code, message); }
  public static ApiException notFound(String code, String message) { return new ApiException(404, code, message); }
  public int getStatus() { return status; }
  public String getErrorCode() { return errorCode; }
}
