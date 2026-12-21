package com.growthclub.service;

import com.growthclub.security.AuthPrincipal;
import com.growthclub.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Date;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.admin.password="})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class MemberDeactivationIntegrationTest {
  private static final String USER="deactivate-member-fixture";
  private static final String OPERATOR="deactivate-operator-fixture";

  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry) {
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))
      throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);
    registry.add("spring.datasource.username",()->"gcw_test");
    registry.add("spring.datasource.password",()->"gcw_test_only");
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired JwtService jwt;
  @Autowired org.apache.ibatis.session.SqlSession session;

  @BeforeEach void fixtures() {
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status,valid_until,archive) VALUES(?, 'DEACTIVATE-MEMBER','Member fixture','member','active','2099-12-31',JSON_OBJECT('letter','Keep history'))",USER);
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status,valid_until) VALUES(?, 'DEACTIVATE-OPERATOR','Operator fixture','operator','active','2099-12-31')",OPERATOR);
    jdbc.update("INSERT INTO sys_admin_users(id,username,password_hash,display_name,role,status,linked_profile_user_id) VALUES(-94060,'deactivate-admin','unused','Administrator','admin','active',NULL),(-94061,'deactivate-linked','unused','Operator','operator','active',?)",OPERATOR);
    jdbc.update("INSERT INTO gcw_member_invites(id,code,display_name,status,bound_user_id) VALUES(-94060,'DEACTIVATE-BOUND','Bound','bound',?),(-94061,'DEACTIVATE-PENDING','Pending','pending',?),(-94062,'DEACTIVATE-REVOKED','Revoked','revoked',?),(-94063,'DEACTIVATE-OTHER','Other','bound',?)",USER,USER,USER,OPERATOR);
    jdbc.update("INSERT INTO gcw_posts(id,user_id,owner_name,tag,title,body,visibility,kind) VALUES(-94060,?,'Member fixture','日常分享','History fixture','Keep this post','public','post')",USER);
  }

  private String token(String id,String type,String role) {
    return "Bearer "+jwt.issue(new AuthPrincipal(id,type,role,"Fixture"));
  }

  @Test void deactivationMatchesOriginalAndImmediatelyInvalidatesMemberSession() throws Exception {
    String memberToken=token(USER,"member","member");
    mvc.perform(get("/member/identity").header("Authorization",memberToken)).andExpect(status().isOk());
    mvc.perform(post("/admin/members/"+USER+"/deactivate").header("Authorization",token("-94060","admin","admin")))
      .andExpect(status().isOk()).andExpect(jsonPath("$.data.ok").value(true));
    assertEquals("expired",jdbc.queryForObject("SELECT status FROM gcw_profiles WHERE user_id=?",String.class,USER));
    assertEquals(jdbc.queryForObject("SELECT CURRENT_DATE()",Date.class),jdbc.queryForObject("SELECT valid_until FROM gcw_profiles WHERE user_id=?",Date.class,USER));
    assertEquals("revoked",jdbc.queryForObject("SELECT status FROM gcw_member_invites WHERE id=-94060",String.class));
    assertEquals("pending",jdbc.queryForObject("SELECT status FROM gcw_member_invites WHERE id=-94061",String.class));
    assertEquals("revoked",jdbc.queryForObject("SELECT status FROM gcw_member_invites WHERE id=-94062",String.class));
    assertEquals("bound",jdbc.queryForObject("SELECT status FROM gcw_member_invites WHERE id=-94063",String.class));
    assertEquals("Keep this post",jdbc.queryForObject("SELECT body FROM gcw_posts WHERE id=-94060",String.class));
    assertEquals("Keep history",jdbc.queryForObject("SELECT JSON_UNQUOTE(JSON_EXTRACT(archive,'$.letter')) FROM gcw_profiles WHERE user_id=?",String.class,USER));
    assertEquals(USER,jdbc.queryForObject("SELECT bound_user_id FROM gcw_member_invites WHERE id=-94060",String.class));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs WHERE action='delete_member' AND target_id=? AND JSON_UNQUOTE(JSON_EXTRACT(detail,'$.action'))='deactivate_and_unbind'",Integer.class,USER));
    session.clearCache();
    mvc.perform(get("/member/identity").header("Authorization",memberToken)).andExpect(status().isUnauthorized());
  }

  @Test void memberAndLinkedAdministratorCannotDeactivateTheirOwnProfile() throws Exception {
    for(String token:new String[]{token(OPERATOR,"member","operator"),token("-94061","admin","operator")}) {
      mvc.perform(post("/admin/members/"+OPERATOR+"/deactivate").header("Authorization",token))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("cannot_deactivate_self"));
    }
    assertEquals("active",jdbc.queryForObject("SELECT status FROM gcw_profiles WHERE user_id=?",String.class,OPERATOR));
    assertEquals("bound",jdbc.queryForObject("SELECT status FROM gcw_member_invites WHERE id=-94063",String.class));
  }

  @Test void permissionAndMissingMemberErrorsDoNotChangeMembership() throws Exception {
    mvc.perform(post("/admin/members/"+OPERATOR+"/deactivate").header("Authorization",token(USER,"member","member")))
      .andExpect(status().isForbidden());
    mvc.perform(post("/admin/members/missing-deactivate-fixture/deactivate").header("Authorization",token("-94060","admin","admin")))
      .andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("not_found"));
    assertEquals("active",jdbc.queryForObject("SELECT status FROM gcw_profiles WHERE user_id=?",String.class,USER));
    assertEquals("bound",jdbc.queryForObject("SELECT status FROM gcw_member_invites WHERE id=-94060",String.class));
  }

  @Test void editingPauseDoesNotPerformPermanentDeactivation() throws Exception {
    mvc.perform(post("/admin/members").header("Authorization",token("-94060","admin","admin"))
      .contentType("application/json").content("{\"user_id\":\""+USER+"\",\"status\":\"paused\"}"))
      .andExpect(status().isOk());
    assertEquals("paused",jdbc.queryForObject("SELECT status FROM gcw_profiles WHERE user_id=?",String.class,USER));
    assertEquals(Date.valueOf("2099-12-31"),jdbc.queryForObject("SELECT valid_until FROM gcw_profiles WHERE user_id=?",Date.class,USER));
    assertEquals("bound",jdbc.queryForObject("SELECT status FROM gcw_member_invites WHERE id=-94060",String.class));
  }
}
