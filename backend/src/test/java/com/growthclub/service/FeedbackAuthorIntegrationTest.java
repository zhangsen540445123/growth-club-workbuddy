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
class FeedbackAuthorIntegrationTest {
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

  @Test void resolvesMemberStaffAndNamespacedAdministratorWithoutIdCollision() {
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status) VALUES('feedback-author','AUTHOR-FIXTURE','Staff author','assistant','active'),('-93001','AUTHOR-COLLISION','Different member','member','active')");
    jdbc.update("INSERT INTO sys_admin_users(id,username,password_hash,display_name,role,status) VALUES(-93001,'feedback-author-fixture','unused','Admin author','admin','active')");
    assertEquals("Staff author",mapper.findFeedbackAuthorName("feedback-author"));
    assertEquals("Admin author",mapper.findFeedbackAuthorName("admin:-93001"));
    assertEquals("Different member",mapper.findFeedbackAuthorName("-93001"));
    assertNull(mapper.findFeedbackAuthorName("missing-feedback-author"));
  }
}
