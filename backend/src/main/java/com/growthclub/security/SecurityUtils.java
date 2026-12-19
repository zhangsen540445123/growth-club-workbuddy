package com.growthclub.security;

import com.growthclub.common.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {
  private SecurityUtils() {}
  public static AuthPrincipal current() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !(auth.getPrincipal() instanceof AuthPrincipal p)) {
      throw ApiException.unauthorized("login_required", "请先登录后再操作。");
    }
    return p;
  }
  public static AuthPrincipal currentOrNull() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !(auth.getPrincipal() instanceof AuthPrincipal p)) return null;
    return p;
  }
  public static String userId() { return current().id(); }
}
