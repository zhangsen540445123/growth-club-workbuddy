package com.growthclub.service;

import com.growthclub.mapper.MemberMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class DisplayNameSyncIntegrationTest {
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry) {
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))
      throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);
    registry.add("spring.datasource.username",()->"gcw_test");
    registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired MemberMapper mapper;
  @Test void logsSyncWithoutOverwritingAmbiguousAdminIdentity() {
    jdbc.update("INSERT INTO gcw_audit_logs(actor_id,actor_name,action) VALUES('name-sync-fixture','Old','name-test'),('1','Admin','name-test')");
    assertEquals(1,mapper.syncAuditDisplayNames("name-sync-fixture","New"));
    assertEquals("New",jdbc.queryForObject("SELECT actor_name FROM gcw_audit_logs WHERE actor_id='name-sync-fixture'",String.class));
    assertEquals(0,mapper.syncAuditDisplayNames("1","Wrong"));
    assertEquals("Admin",jdbc.queryForObject("SELECT actor_name FROM gcw_audit_logs WHERE actor_id='1' AND action='name-test'",String.class));
  }
}
