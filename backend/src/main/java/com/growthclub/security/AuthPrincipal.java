package com.growthclub.security;

public record AuthPrincipal(String id, String userType, String role, String displayName) {
  public boolean isAdminAccount() { return "admin".equals(userType); }
  public boolean isMemberAccount() { return "member".equals(userType); }
}
