package com.growthclub.auth;

import com.growthclub.config.AppProperties;
import com.growthclub.mapper.AdminMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class AdminBootstrap {
  private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
  private final AppProperties props;
  private final AdminMapper mapper;
  private final PasswordEncoder encoder;
  public AdminBootstrap(AppProperties props, AdminMapper mapper, PasswordEncoder encoder) {
    this.props = props; this.mapper = mapper; this.encoder = encoder;
  }
  @EventListener(ApplicationReadyEvent.class)
  public void init() {
    String username = props.admin().username();
    String password = props.admin().password();
    if (username == null || username.isBlank() || password == null || password.isBlank()) {
      log.warn("ADMIN_USERNAME/ADMIN_PASSWORD not configured; admin bootstrap skipped");
      return;
    }
    if (mapper.countByUsername(username) > 0) return;
    mapper.insert(Map.of(
      "username", username,
      "passwordHash", encoder.encode(password),
      "displayName", props.admin().displayName() == null ? "平台管理员" : props.admin().displayName(),
      "role", "admin",
      "status", "active"
    ));
    log.info("Initial admin account created: {}", username);
  }
}
