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
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.admin.password="})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class YearManagementIntegrationTest {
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
  private String authorization;

  @BeforeEach void fixtures() {
    jdbc.update("INSERT INTO sys_admin_users(id,username,password_hash,display_name,role,status) VALUES(-94100,'year-admin-fixture','unused','Year administrator','admin','active')");
    jdbc.update("DELETE FROM gcw_years WHERE year IN (1999,2000,2087,2088,2089,2100,2101)");
    authorization="Bearer "+jwt.issue(new AuthPrincipal("-94100","admin","admin","Year administrator"));
  }
  private void save(String body) throws Exception {
    mvc.perform(post("/admin/years").header("Authorization",authorization).contentType("application/json").content(body))
      .andExpect(status().isOk());
  }
  @Test void blankOrMissingThemePreservesExistingThemeWhileUpdatingStatus() throws Exception {
    save("{\"year\":2087,\"theme\":\"Original theme\",\"active\":true}");
    save("{\"year\":2087,\"theme\":\"\",\"active\":false}");
    assertEquals("Original theme",jdbc.queryForObject("SELECT annual_theme FROM gcw_years WHERE year=2087",String.class));
    assertEquals("archived",jdbc.queryForObject("SELECT status FROM gcw_years WHERE year=2087",String.class));
    save("{\"year\":2087,\"active\":true}");
    assertEquals("Original theme",jdbc.queryForObject("SELECT annual_theme FROM gcw_years WHERE year=2087",String.class));
    save("{\"year\":2087,\"theme\":\"Replacement\",\"active\":true}");
    assertEquals("Replacement",jdbc.queryForObject("SELECT annual_theme FROM gcw_years WHERE year=2087",String.class));
  }
  @Test void newYearWithBlankThemeStoresNullAsOriginalDoes() throws Exception {
    save("{\"year\":2088,\"theme\":\"\",\"active\":false}");
    assertNull(jdbc.queryForObject("SELECT annual_theme FROM gcw_years WHERE year=2088",String.class));
  }
  @Test void outOfRangeAndMissingYearsAreRejectedWithoutRowsOrAudit() throws Exception {
    for(String body:new String[]{"{\"year\":1999}","{\"year\":2101}","{}"})
      mvc.perform(post("/admin/years").header("Authorization",authorization).contentType("application/json").content(body))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("invalid_input"));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_years WHERE year IN (0,1999,2101)",Integer.class));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs WHERE actor_id='-94100'",Integer.class));
    save("{\"year\":2000,\"active\":false}");
    save("{\"year\":2100,\"active\":false}");
    assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_years WHERE year IN (2000,2100)",Integer.class));
  }
  @Test void activationOfMissingYearReturnsNotFoundAndExistingActivationIsIdempotent() throws Exception {
    mvc.perform(post("/admin/years/2089/activate").header("Authorization",authorization))
      .andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("not_found"));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs WHERE actor_id='-94100'",Integer.class));
    save("{\"year\":2089,\"theme\":\"Keep\",\"active\":false}");
    for(int index=0;index<2;index++)
      mvc.perform(post("/admin/years/2089/activate").header("Authorization",authorization)).andExpect(status().isOk());
    assertEquals("active",jdbc.queryForObject("SELECT status FROM gcw_years WHERE year=2089",String.class));
    assertEquals("Keep",jdbc.queryForObject("SELECT annual_theme FROM gcw_years WHERE year=2089",String.class));
  }
}
