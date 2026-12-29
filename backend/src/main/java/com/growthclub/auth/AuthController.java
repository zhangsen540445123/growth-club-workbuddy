package com.growthclub.auth;

import com.growthclub.common.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
public class AuthController {
  private final AuthService authService;
  public AuthController(AuthService authService) { this.authService = authService; }

  public record WechatLoginRequest(String code, String nickName, String avatarUrl) {}
  public record WechatPhoneRequest(String pendingToken, String phoneCode) {}
  public record WechatStatusRequest(String pendingToken) {}
  public record AdminLoginRequest(String username, String password) {}

  @PostMapping("/auth/wechat/login")
  public ApiResponse<Map<String,Object>> wechatLogin(@RequestBody WechatLoginRequest req) {
    return ApiResponse.success(authService.wechatLogin(req.code(), req.nickName(), req.avatarUrl()));
  }

  @PostMapping("/auth/wechat/phone")
  public ApiResponse<Map<String,Object>> bindPhone(@RequestBody WechatPhoneRequest req) {
    return ApiResponse.success(authService.bindPhone(req.pendingToken(), req.phoneCode()));
  }

  @PostMapping("/auth/wechat/status")
  public ApiResponse<Map<String,Object>> status(@RequestBody WechatStatusRequest req) {
    return ApiResponse.success(authService.wechatStatus(req.pendingToken()));
  }

  @PostMapping("/admin/auth/login")
  public ApiResponse<Map<String,Object>> adminLogin(@RequestBody AdminLoginRequest req) {
    return ApiResponse.success(authService.adminLogin(req.username(), req.password()));
  }

  @GetMapping("/auth/me")
  public ApiResponse<Map<String,Object>> me() {
    return ApiResponse.success(authService.currentIdentity());
  }
}
