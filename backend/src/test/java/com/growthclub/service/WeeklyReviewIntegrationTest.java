package com.growthclub.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiException;
import com.growthclub.mapper.MemberMapper;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class WeeklyReviewIntegrationTest {
  private static final String USER="weekly-review-fixture", WEEK="2026-12-14";
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry) {
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))
      throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);
    registry.add("spring.datasource.username",()->"gcw_test");
    registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired MemberService service;
  @Autowired MemberMapper mapper;
  @Autowired ObjectMapper json;

  @BeforeEach void login(){
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status) VALUES(?,?,'Review fixture','member','active')",USER,"WEEKLY-REVIEW-FIXTURE");
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(USER,"member","member","Review fixture"),null,List.of()));
  }
  @AfterEach void logout(){SecurityContextHolder.clearContext();}

  @Test void freeTextIsStoredWithoutReferenceQuestionsAndReloaded() throws Exception {
    String text="A quiet week\nA second line";
    long post=((Number)service.saveReview(WEEK,List.of(text),"private",false).get("post_id")).longValue();
    assertEquals(text,jdbc.queryForObject("SELECT body FROM gcw_posts WHERE id=?",String.class,post));
    var row=mapper.findReview(USER,LocalDate.parse(WEEK));
    assertEquals(text,json.readTree(String.valueOf(row.get("answers"))).get(0).asText());
    assertNull(row.get("draft"));
    @SuppressWarnings("unchecked") var reviews=(Map<String,Object>)service.myState().get("reviews");
    @SuppressWarnings("unchecked") var review=(Map<String,Object>)reviews.get(WEEK);
    assertEquals(List.of(text),review.get("answers"));
  }
  @Test void legacyAnswersJoinAllNonblankEntriesEvenBeyondTemplateLength(){
    long post=((Number)service.saveReview(WEEK,Arrays.asList(" first ",null," ","second","third","fourth","fifth","sixth"),"public",false).get("post_id")).longValue();
    assertEquals("first\n\nsecond\n\nthird\n\nfourth\n\nfifth\n\nsixth",jdbc.queryForObject("SELECT body FROM gcw_posts WHERE id=?",String.class,post));
  }
  @Test void submitClearsDraftAndLateDraftCannotReappearOrChangeVisibility(){
    service.saveReview(WEEK,List.of("draft"),"private",true);
    assertNotNull(mapper.findReview(USER,LocalDate.parse(WEEK)).get("draft"));
    service.saveReview(WEEK,List.of("submitted"),"public",false);
    service.saveReview(WEEK,List.of("late draft"),"private",true);
    var row=mapper.findReview(USER,LocalDate.parse(WEEK));
    assertNull(row.get("draft"));
    assertEquals("public",row.get("visibility"));
    assertEquals("submitted",jdbc.queryForObject("SELECT body FROM gcw_posts WHERE id=?",String.class,row.get("postId")));
  }
  @Test void sameWeekEditsReusePostAndRewardOnlyOnce(){
    var first=service.saveReview(WEEK,List.of("first"),"private",false);
    var second=service.saveReview(WEEK,List.of("edited"),"public",false);
    assertEquals(first.get("post_id"),second.get("post_id"));
    assertEquals(0,second.get("points"));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_posts WHERE user_id=? AND kind='review'",Integer.class,USER));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_points_ledger WHERE user_id=? AND kind='review' AND ref_id=?",Integer.class,USER,WEEK));
  }
  @Test void emptyContentDoesNotCreateAReview(){
    assertThrows(ApiException.class,()->service.saveReview(WEEK,Arrays.asList(null," \n "),"private",false));
    assertNull(mapper.findReview(USER,LocalDate.parse(WEEK)));
  }
}
