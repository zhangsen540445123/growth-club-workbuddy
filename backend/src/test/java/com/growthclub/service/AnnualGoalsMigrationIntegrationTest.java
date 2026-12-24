package com.growthclub.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.annualgoals.AnnualGoalArchives;
import com.growthclub.common.JsonSupport;
import com.growthclub.mapper.MemberMapper;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class AnnualGoalsMigrationIntegrationTest {
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry){
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity?"))throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired MemberMapper mapper;
  @Autowired ObjectMapper json;

  @Test void upgradeMigratesLegacyOnceAndWritesPreserveOtherYearsAndArchives() throws Exception {
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status,archive) VALUES('annual-fixture','ANNUAL-FIXTURE','Annual','member','active',JSON_OBJECT('goals',JSON_ARRAY('Original'),'letter','Keep me'))");
    String migration=new ClassPathResource("db/migration/V10__annual_goals_by_year.sql").getContentAsString(StandardCharsets.UTF_8);
    jdbc.update(migration);
    int year=AnnualGoalArchives.currentYear();
    var helper=new JsonSupport(json);
    assertEquals("Original",AnnualGoalArchives.local(mapper.findProfile("annual-fixture").get("archive"),year,helper).getFirst());
    mapper.setAnnualGoals("annual-fixture",year-1,json.writeValueAsString(Collections.nCopies(9,"Previous")));
    mapper.setAnnualGoals("annual-fixture",year,json.writeValueAsString(Collections.nCopies(9,"Current")));
    jdbc.update(migration);
    Object archive=mapper.findProfile("annual-fixture").get("archive");
    assertEquals("Current",AnnualGoalArchives.local(archive,year,helper).getFirst());
    assertEquals("Previous",AnnualGoalArchives.local(archive,year-1,helper).getFirst());
    var tree=json.readTree(archive.toString());assertEquals("Keep me",tree.path("letter").asText());assertEquals("Original",tree.path("goals").get(0).asText());
    assertTrue(AnnualGoalArchives.local(archive,year+1,helper).stream().allMatch(String::isEmpty));
  }
}
