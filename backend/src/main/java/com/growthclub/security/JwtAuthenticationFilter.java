package com.growthclub.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
  private final JwtService jwtService;
  private final CurrentIdentityResolver identities;
  public JwtAuthenticationFilter(JwtService jwtService,CurrentIdentityResolver identities) { this.jwtService = jwtService; this.identities=identities; }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String header = request.getHeader("Authorization");
    if (header != null && header.startsWith("Bearer ")) {
      try {
        AuthPrincipal principal = identities.resolve(jwtService.parse(header.substring(7).trim()));
        if(principal==null)throw new IllegalArgumentException("Inactive identity");
        String authority = principal.isAdminAccount() ? "ROLE_ADMIN_ACCOUNT" : "ROLE_MEMBER";
        var authorities=new java.util.ArrayList<SimpleGrantedAuthority>();
        authorities.add(new SimpleGrantedAuthority(authority));
        if(CurrentIdentityResolver.staff(principal.role()))authorities.add(new SimpleGrantedAuthority("ROLE_STAFF"));
        var auth = new UsernamePasswordAuthenticationToken(principal, null,
          authorities);
        SecurityContextHolder.getContext().setAuthentication(auth);
      } catch (Exception ignored) {
        SecurityContextHolder.clearContext();
      }
    }
    chain.doFilter(request, response);
  }
}
