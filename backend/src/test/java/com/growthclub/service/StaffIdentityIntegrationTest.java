package com.growthclub.service;

import com.growthclub.security.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.admin.password="})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class StaffIdentityIntegrationTest {
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry) {
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);
    registry.add("spring.datasource.username",()->"gcw_test");
    registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired JwtService jwt;
  @Autowired ObjectMapper json;
  @Autowired org.apache.ibatis.session.SqlSession session;
  String token(String id,String type,String role) { return "Bearer "+jwt.issue(new AuthPrincipal(id,type,role,"Stale Name")); }

  @Test void currentRolesAndAccountStatusControlEveryRequest() throws Exception {
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status) VALUES('staff-fixture','STAFF-FIXTURE','Current Name','assistant','active')");
    jdbc.update("INSERT INTO sys_admin_users(id,username,password_hash,display_name,role,status,linked_profile_user_id) VALUES(-99001,'staff-fixture','unused','Old','admin','active','staff-fixture'),(-99002,'operator-fixture','unused','Operator','operator','active',NULL)");
    String linked=token("-99001","admin","admin"),operator=token("-99002","admin","admin"),staffMember=token("staff-fixture","member","member");
    mvc.perform(get("/admin/state").header("Authorization",linked)).andExpect(status().isOk()).andExpect(jsonPath("$.data.role").value("assistant")).andExpect(jsonPath("$.data.invites").isEmpty());
    mvc.perform(get("/admin/state").header("Authorization",operator)).andExpect(status().isOk()).andExpect(jsonPath("$.data.role").value("operator"))
      .andExpect(jsonPath("$.data.enums.permissions.mine.manage_members").value(true))
      .andExpect(jsonPath("$.data.enums.permissions.mine.manage_roles").value(false));
    mvc.perform(post("/admin/permissions").header("Authorization",operator).contentType("application/json").content("{\"role\":\"assistant\",\"key\":\"manage_rules\",\"enabled\":true}")).andExpect(status().isForbidden());
    mvc.perform(get("/admin/state").header("Authorization",staffMember)).andExpect(status().isOk()).andExpect(jsonPath("$.data.role").value("assistant"));
    jdbc.update("UPDATE gcw_profiles SET role='member' WHERE user_id='staff-fixture'");
    session.clearCache();
    mvc.perform(get("/admin/state").header("Authorization",linked)).andExpect(status().isUnauthorized());
    mvc.perform(get("/admin/state").header("Authorization",staffMember)).andExpect(status().isForbidden());
    jdbc.update("UPDATE gcw_profiles SET role='assistant',status='paused' WHERE user_id='staff-fixture'");
    session.clearCache();
    mvc.perform(get("/admin/state").header("Authorization",linked)).andExpect(status().isUnauthorized());
    mvc.perform(get("/member/state").header("Authorization",staffMember)).andExpect(status().isUnauthorized());
    jdbc.update("UPDATE sys_admin_users SET status='paused' WHERE id=-99002");
    session.clearCache();
    mvc.perform(get("/admin/state").header("Authorization",operator)).andExpect(status().isUnauthorized());
  }

  @Test void administratorCanManageLinkedAccountsWithoutExposingPasswordHashes() throws Exception {
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status) VALUES('new-staff-fixture','NEW-STAFF-FIXTURE','New Staff','operator','active')");
    String admin=token("1","admin","admin");
    String payload=json.writeValueAsString(Map.of("username","new-staff-fixture","linkedProfileUserId","new-staff-fixture","password","local_test_only_123","status","active"));
    mvc.perform(post("/admin/staff-accounts").header("Authorization",admin).contentType("application/json").content(payload)).andExpect(status().isOk());
    String response=mvc.perform(get("/admin/staff-accounts").header("Authorization",admin)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    assertFalse(response.contains("password"));
    assertTrue(response.contains("new-staff-fixture"));
    assertEquals("new-staff-fixture",jdbc.queryForObject("SELECT linked_profile_user_id FROM sys_admin_users WHERE username='new-staff-fixture'",String.class));
    mvc.perform(post("/admin/staff-accounts").header("Authorization",admin).contentType("application/json").content(payload)).andExpect(status().isBadRequest());
  }
}
