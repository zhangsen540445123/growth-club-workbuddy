package com.growthclub.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.mapper.MemberMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class MemberArchiveIntegrationTest {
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
  @Autowired ObjectMapper json;

  @Test void profileReloadContainsAllSavedArchiveFields() throws Exception {
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status,archive) VALUES('archive-fixture','ARCHIVE-FIXTURE','Archive','member','active',JSON_OBJECT())");
    mapper.setArchive("archive-fixture","letter",json.writeValueAsString("Five year letter"));
    mapper.setArchive("archive-fixture","vision",json.writeValueAsString("shared/archive-fixture/image.png"));
    mapper.setArchive("archive-fixture","goals",json.writeValueAsString(List.of("Health","Learning")));
    Object raw=mapper.findProfile("archive-fixture").get("archive");
    assertNotNull(raw);
    var archive=json.readTree(String.valueOf(raw));
    assertEquals("Five year letter",archive.get("letter").asText());
    assertEquals("shared/archive-fixture/image.png",archive.get("vision").asText());
    assertEquals(2,archive.get("goals").size());
    assertEquals("Health",archive.get("goals").get(0).asText());
  }

  @Test void combinedLetterUpdatePreservesOtherArchivesAndSupportsRemoval() throws Exception {
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status,archive) VALUES('letter-fixture','LETTER-FIXTURE','Letter','member','active',JSON_OBJECT('letter','Old letter','vision','old-path','goals',JSON_ARRAY('Health')))");
    mapper.setLetterArchive("letter-fixture","A quoted \"letter\"\nwith another line","new-image");
    var archive=json.readTree(String.valueOf(mapper.findProfile("letter-fixture").get("archive")));
    assertEquals("A quoted \"letter\"\nwith another line",archive.get("letter").asText());
    assertEquals("new-image",archive.get("vision").asText());assertEquals("Health",archive.get("goals").get(0).asText());
    mapper.setLetterArchive("letter-fixture","Keep letter","");
    archive=json.readTree(String.valueOf(mapper.findProfile("letter-fixture").get("archive")));
    assertEquals("",archive.get("vision").asText());assertEquals("Keep letter",archive.get("letter").asText());
    assertEquals("Health",archive.get("goals").get(0).asText());
  }
}
