package com.growthclub.service;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.LinkedHashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.admin.password="})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class FeedbackSourceIntegrationTest {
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
  @Autowired ObjectMapper json;
  private String authorization;

  @BeforeEach void fixtures() {
    jdbc.update("INSERT INTO sys_admin_users(id,username,password_hash,display_name,role,status) VALUES(-94200,'feedback-source-admin','unused','Source administrator','admin','active')");
    authorization="Bearer "+jwt.issue(new AuthPrincipal("-94200","admin","admin","Source administrator"));
  }
  private Map<String,Object> payload(String source) {
    Map<String,Object> body=new LinkedHashMap<>(Map.of("user_id","feedback-source-fixture","title","Source validation","body","Human feedback","status","draft"));
    if(source!=null)body.put("source",source);
    return body;
  }
  private void reject(Map<String,Object> body) throws Exception {
    mvc.perform(post("/admin/feedback").header("Authorization",authorization).contentType("application/json").content(json.writeValueAsString(body)))
      .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("source_must_be_human"));
  }
  @Test void automatedSourcesAreRejectedBeforeCreatingFeedbackOrAudit() throws Exception {
    for(String source:new String[]{"\u81ea\u52a8\u751f\u6210","\u4eba\u5de5+\u81ea\u52a8\u6574\u7406","AI summary","ai summary","Ai summary"})reject(payload(source));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_growth_feedback WHERE user_id='feedback-source-fixture'",Integer.class));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs WHERE actor_id='-94200'",Integer.class));
  }
  @Test void rejectedUpdatePreservesExistingHumanFeedbackAndStatus() throws Exception {
    jdbc.update("INSERT INTO gcw_growth_feedback(id,user_id,title,body,source,status) VALUES(-94201,'feedback-source-fixture','Keep title','Keep body','Human','reviewed')");
    var body=payload("\u81ea\u52a8\u751f\u6210");body.put("id",-94201);
    reject(body);
    var row=jdbc.queryForMap("SELECT title,body,source,status FROM gcw_growth_feedback WHERE id=-94201");
    assertEquals(Map.of("title","Keep title","body","Keep body","source","Human","status","reviewed"),row);
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs WHERE actor_id='-94200'",Integer.class));
  }
  @Test void manualAndDefaultSourcesRemainSupported() throws Exception {
    for(String source:new String[]{"\u4eba\u5de5\u7f16\u8f91",null,""})
      mvc.perform(post("/admin/feedback").header("Authorization",authorization).contentType("application/json").content(json.writeValueAsString(payload(source))))
        .andExpect(status().isOk());
    assertEquals(3,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_growth_feedback WHERE user_id='feedback-source-fixture' AND source=? AND status='draft'",Integer.class,"\u4eba\u5de5\u7f16\u8f91"));
  }
}
