package com.growthclub.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Admin admin, Wechat wechat, Storage storage, String baseUrl) {
  public record Jwt(String secret, long expirationHours) {}
  public record Admin(String username, String password, String displayName) {}
  public record Wechat(String appId, String appSecret, boolean mockCodeEnabled) {}
  public record Storage(String type, String uploadPath, String publicBaseUrl, long maxImageBytes, long maxVideoBytes) {}
}
