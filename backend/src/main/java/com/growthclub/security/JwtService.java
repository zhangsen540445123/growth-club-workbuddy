package com.growthclub.security;

import com.growthclub.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Service
public class JwtService {
  private final SecretKey key;
  private final long expirationHours;
  public JwtService(AppProperties props) {
    String secret = props.jwt() == null ? "" : props.jwt().secret();
    if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
      secret = "growth-club-workbuddy-default-jwt-secret-change-me-2026";
    }
    this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    this.expirationHours = props.jwt() == null || props.jwt().expirationHours() <= 0 ? 168 : props.jwt().expirationHours();
  }
  public String issue(AuthPrincipal principal) {
    Instant now = Instant.now();
    return Jwts.builder()
      .subject(principal.id())
      .claim("type", principal.userType())
      .claim("role", principal.role())
      .claim("name", principal.displayName())
      .issuedAt(Date.from(now))
      .expiration(Date.from(now.plus(expirationHours, ChronoUnit.HOURS)))
      .signWith(key)
      .compact();
  }
  public AuthPrincipal parse(String token) {
    Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    return new AuthPrincipal(claims.getSubject(), String.valueOf(claims.get("type")),
      String.valueOf(claims.get("role")), String.valueOf(claims.get("name")));
  }
}
