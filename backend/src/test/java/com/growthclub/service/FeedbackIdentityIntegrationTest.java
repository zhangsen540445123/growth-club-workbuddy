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
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class FeedbackIdentityIntegrationTest {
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

  @Test void listedFeedbackRetainsIdentityForEditAndPublish() {
    jdbc.update("INSERT INTO gcw_growth_feedback(id,user_id,title,body,source,status) VALUES(-92001,'feedback-fixture','Feedback identity','Draft','Human','draft')");
    var row=mapper.listAllFeedback().stream()
        .filter(f->"feedback-fixture".equals(f.get("user_id"))).findFirst().orElseThrow();
    assertNotNull(row.get("id"));
    long id=((Number)row.get("id")).longValue();
    assertEquals(1,mapper.updateFeedback(Map.of("id",id,"userId","feedback-fixture",
        "title","Feedback identity","body","Reviewed","source","Human","status","reviewed","authorId","test")));
    assertEquals(1,mapper.publishFeedback(id));
    assertEquals("published",mapper.findFeedback(id).get("status"));
    assertEquals("Reviewed",mapper.findFeedback(id).get("body"));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_growth_feedback WHERE user_id='feedback-fixture'",Integer.class));
  }
}
