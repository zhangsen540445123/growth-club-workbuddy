package com.growthclub.annualgoals;

import com.growthclub.security.AuthPrincipal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.admin.password="})
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
class AnnualGoalsEndpointIntegrationTest {
  @DynamicPropertySource static void database(DynamicPropertyRegistry registry){
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity?"))throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @MockBean TimeManagerClient upstream;

  @Test void memberEndpointKeepsSuccessAndLocalContentWhenExternalCredentialsFail() throws Exception {
    int year=AnnualGoalArchives.currentYear();
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status,contact,archive) VALUES('annual-http','ANNUAL-HTTP','Annual','member','active','13800000000',JSON_OBJECT('goalsByYear',JSON_OBJECT(?,JSON_ARRAY('Keep local'))))",String.valueOf(year));
    when(upstream.query("13800000000",year)).thenReturn(new TimeManagerClient.Result("auth_failed",null));
    var auth=new UsernamePasswordAuthenticationToken(new AuthPrincipal("annual-http","member","member","Annual"),null,List.of(new SimpleGrantedAuthority("ROLE_MEMBER")));
    mvc.perform(get("/member/annual-goals").with(authentication(auth)))
        .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
        .andExpect(jsonPath("$.data.year").value(year)).andExpect(jsonPath("$.data.remoteStatus").value("auth_failed"))
        .andExpect(jsonPath("$.data.localGoals[0]").value("Keep local"))
        .andExpect(jsonPath("$.data.cells[4].label").value("生命状态"));
    verify(upstream).query("13800000000",year);
  }
  @Test void anonymousCannotQueryAnnualGoals() throws Exception {
    mvc.perform(get("/member/annual-goals")).andExpect(status().isUnauthorized());verifyNoInteractions(upstream);
  }
  @Test void manualMemberWithoutPhoneKeepsLocalGoalsAndNeverCallsTimeManager() throws Exception {
    int year=AnnualGoalArchives.currentYear();
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status,contact,membership_method,archive) VALUES('manual-annual','MANUAL-ANNUAL','Manual','member','active',NULL,'MANUAL_REVIEW',JSON_OBJECT('goalsByYear',JSON_OBJECT(?,JSON_ARRAY('Local goal'))))",String.valueOf(year));
    var auth=new UsernamePasswordAuthenticationToken(new AuthPrincipal("manual-annual","member","member","Manual"),null,List.of(new SimpleGrantedAuthority("ROLE_MEMBER")));
    mvc.perform(get("/member/annual-goals").with(authentication(auth)))
      .andExpect(status().isOk()).andExpect(jsonPath("$.data.remoteStatus").value("no_phone"))
      .andExpect(jsonPath("$.data.localGoals[0]").value("Local goal"));
    verifyNoInteractions(upstream);
  }
}
