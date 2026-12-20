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
class AdminPostFilterIntegrationTest {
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

  @Test void listAndCountApplyTheSameYearSearchAndScopeBeforePagination() {
    jdbc.update("INSERT INTO gcw_courses(id,year,month,title) VALUES(-91001,2024,1,'Filter test'),(-91002,2025,1,'Filter test')");
    jdbc.update("INSERT INTO gcw_posts(user_id,body,kind,course_id) VALUES('filter-test','UniqueFilterFixture','assignment',-91001),('filter-test','UniqueFilterFixture','assignment',-91002),('filter-test','UniqueFilterFixture','assignment',-91002)");
    assertEquals(2,mapper.countAdminPosts("assignment","UniqueFilterFixture","待反馈",2025));
    var page1=mapper.listAdminPosts("assignment","UniqueFilterFixture","待反馈",1,0,2025);
    var page2=mapper.listAdminPosts("assignment","UniqueFilterFixture","待反馈",1,1,2025);
    assertEquals(1,page1.size());
    assertNotEquals(page1.getFirst().get("id"),page2.getFirst().get("id"));
    assertEquals(-91002L,((Number)page1.getFirst().get("courseId")).longValue());
    assertEquals(3,mapper.countAdminPosts(null,"UniqueFilterFixture",null,null));
    assertEquals(0,mapper.countAdminPosts(null,"UniqueFilterFixture",null,2023));
  }
}
