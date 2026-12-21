package com.growthclub.service;

import com.growthclub.common.ApiException;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class RequiredOptionIntegrationTest {
  private static final String USER="required-option-fixture";

  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry) {
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))
      throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);
    registry.add("spring.datasource.username",()->"gcw_test");
    registry.add("spring.datasource.password",()->"gcw_test_only");
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired MemberService member;
  @Autowired AdminService admin;

  @BeforeEach void fixtures() {
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status,archive) VALUES(?, 'REQUIRED-OPTION-FIXTURE','Required option','member','active',JSON_OBJECT('letter','Unchanged'))",USER);
    jdbc.update("INSERT INTO gcw_questions(id,user_id,body) VALUES(-94001,?,'Required option question')",USER);
  }

  @AfterEach void clearIdentity() { SecurityContextHolder.clearContext(); }

  @Test void missingArchiveKindRejectsBeforeChangingSavedArchive() {
    authenticate(new AuthPrincipal(USER,"member","member","Fixture member"));
    String before=jdbc.queryForObject("SELECT archive FROM gcw_profiles WHERE user_id=?",String.class,USER);
    for(String kind:new String[]{null,"","unknown"}) {
      rejected(()->member.saveArchive(kind,"Must not be saved"),"invalid_input");
    }
    assertEquals(before,jdbc.queryForObject("SELECT archive FROM gcw_profiles WHERE user_id=?",String.class,USER));
  }

  @Test void missingRoleRejectsBeforeChangingMemberPermissions() {
    authenticate(new AuthPrincipal("validation-admin","admin","admin","Fixture administrator"));
    for(String role:new String[]{null,"","unknown"}) {
      rejected(()->admin.setRole(USER,role),"invalid_role");
    }
    assertEquals("member",jdbc.queryForObject("SELECT role FROM gcw_profiles WHERE user_id=?",String.class,USER));
  }

  @Test void missingQuestionStatusRejectsBeforeChangingStatusOrSendingNotification() {
    authenticate(new AuthPrincipal("validation-admin","admin","admin","Fixture administrator"));
    String before=jdbc.queryForObject("SELECT status FROM gcw_questions WHERE id=-94001",String.class);
    for(String status:new String[]{null,"","unknown"}) {
      rejected(()->admin.setQuestionStatus(-94001,status),"invalid_status");
    }
    assertEquals(before,jdbc.queryForObject("SELECT status FROM gcw_questions WHERE id=-94001",String.class));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_notifications WHERE user_id=?",Integer.class,USER));
  }

  private void authenticate(AuthPrincipal principal) {
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,null,List.of()));
  }

  private void rejected(Runnable action,String code) {
    ApiException error=assertThrows(ApiException.class,action::run);
    assertEquals(400,error.getStatus());
    assertEquals(code,error.getErrorCode());
  }
}
