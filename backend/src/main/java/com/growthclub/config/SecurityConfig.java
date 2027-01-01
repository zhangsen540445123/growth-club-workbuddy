package com.growthclub.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiResponse;
import com.growthclub.common.RequestLoggingFilter;
import com.growthclub.security.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {
  @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtFilter, ObjectMapper mapper) throws Exception {
    http.csrf(csrf -> csrf.disable())
      .cors(cors -> {})
      .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
      .authorizeHttpRequests(auth -> auth
        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
        .requestMatchers("/auth/wechat/**", "/admin/auth/login").permitAll()
        .requestMatchers(HttpMethod.POST, "/vod/callback").permitAll()
        .requestMatchers(HttpMethod.GET, "/public/contents", "/public/contents/**").permitAll()
        .requestMatchers(HttpMethod.GET, "/public/library", "/public/courses/**").permitAll()
        .requestMatchers(HttpMethod.GET, "/media/stream/*").permitAll()
        .requestMatchers(HttpMethod.HEAD, "/media/stream/*").permitAll()
        .requestMatchers(HttpMethod.GET, "/files/public/**").permitAll()
        .requestMatchers(HttpMethod.GET, "/appearance/active", "/appearance/builtin/*/*.png", "/appearance/icons/*.png").permitAll()
        .requestMatchers("/admin/**").hasRole("STAFF")
        .requestMatchers("/member/**").hasRole("MEMBER")
        .anyRequest().authenticated())
      .exceptionHandling(e -> e.authenticationEntryPoint((req, res, ex) -> {
        req.setAttribute(RequestLoggingFilter.ERROR_CODE_ATTRIBUTE, "login_required");
        res.setStatus(401);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write(mapper.writeValueAsString(ApiResponse.error(401, "请先登录后再操作。", "login_required")));
      }).accessDeniedHandler((req, res, ex) -> {
        req.setAttribute(RequestLoggingFilter.ERROR_CODE_ATTRIBUTE, "forbidden");
        res.setStatus(403);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write(mapper.writeValueAsString(ApiResponse.error(403, "当前身份没有这项操作的权限。", "forbidden")));
      }))
      .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
    return http.build();
  }

  @Bean
  CorsConfigurationSource corsConfigurationSource() {
    CorsConfiguration c = new CorsConfiguration();
    c.setAllowedOriginPatterns(List.of("*"));
    c.setAllowedMethods(List.of("GET", "HEAD", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
    c.setAllowedHeaders(List.of("*"));
    c.setExposedHeaders(List.of("Authorization", RequestLoggingFilter.REQUEST_ID_HEADER));
    c.setAllowCredentials(false);
    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", c);
    return source;
  }
}
