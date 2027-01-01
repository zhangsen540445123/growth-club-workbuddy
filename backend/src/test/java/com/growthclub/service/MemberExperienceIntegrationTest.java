package com.growthclub.service;

import com.growthclub.common.ApiException;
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
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class MemberExperienceIntegrationTest {
  static final String USER="experience-fixture",OTHER="experience-other";
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry){
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Requires isolated local database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired MemberExperienceService service;
  @Autowired MemberService member;
  @BeforeEach void login(){
    for(String uid:List.of(USER,OTHER))jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status) VALUES(?,?,?,'member','active')",uid,uid,uid);
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(USER,"member","member","Fixture"),null,List.of()));
  }
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  void post(String uid,String visibility,boolean hidden,String age){jdbc.update("INSERT INTO gcw_posts(user_id,body,visibility,hidden,created_at) VALUES(?,'feed fixture',?,?,"+age+")",uid,visibility,hidden);}
  long total(){return ((Number)service.feedBadge().get("total")).longValue();}
  long recentOtherCount(){return jdbc.queryForObject("SELECT COUNT(*) FROM gcw_posts WHERE user_id<>? AND visibility='public' AND hidden=0 AND created_at>NOW(3)-INTERVAL 7 DAY AND created_at<=NOW(3)",Long.class,USER);}
  @Test void firstReadUsesSevenDaysAndExcludesOwnPrivateHiddenAndFuture(){
    long baseline=recentOtherCount();
    post(OTHER,"public",false,"NOW(3)-INTERVAL 1 DAY");
    post(OTHER,"private",false,"NOW(3)-INTERVAL 1 DAY");post(OTHER,"public",true,"NOW(3)-INTERVAL 1 DAY");
    post(USER,"public",false,"NOW(3)-INTERVAL 1 DAY");post(OTHER,"public",false,"NOW(3)-INTERVAL 8 DAY");post(OTHER,"public",false,"NOW(3)+INTERVAL 1 DAY");
    assertEquals(baseline+1,total());assertEquals(false,service.feedBadge().get("hide"));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_user_prefs WHERE user_id=?",Integer.class,USER));
  }
  @Test void badgeReportsExactCountAndReadDoesNotChangeNotifications(){
    long expected=recentOtherCount()+102;
    for(int i=0;i<102;i++)post(OTHER,"public",false,"NOW(3)-INTERVAL 1 DAY");
    jdbc.update("INSERT INTO gcw_notifications(user_id,title) VALUES(?,'keep unread')",USER);
    assertEquals(expected,((Number)service.feedBadge().get("count")).longValue());
    service.touchFeed();assertEquals(0,total());
    assertNull(jdbc.queryForObject("SELECT read_at FROM gcw_notifications WHERE user_id=? AND title='keep unread'",Object.class,USER));
    jdbc.update("UPDATE gcw_user_prefs SET last_seen_feed_at=NOW(3)-INTERVAL 1 HOUR WHERE user_id=?",USER);
    post(OTHER,"public",false,"NOW(3)-INTERVAL 1 MINUTE");
    member.markAllNotificationsRead();assertEquals(1,total());
  }
  @Test void preferenceIsPerUserPersistsAndDoesNotAdvanceAnExistingWatermark(){
    jdbc.update("INSERT INTO gcw_user_prefs(user_id,last_seen_feed_at) VALUES(?,'2026-01-01')",USER);
    Object before=jdbc.queryForObject("SELECT last_seen_feed_at FROM gcw_user_prefs WHERE user_id=?",Object.class,USER);
    assertEquals(true,service.setFeedBadge(true).get("hide"));assertEquals(true,service.feedBadge().get("hide"));
    assertEquals(before,jdbc.queryForObject("SELECT last_seen_feed_at FROM gcw_user_prefs WHERE user_id=?",Object.class,USER));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_user_prefs WHERE user_id=?",Integer.class,OTHER));
    assertEquals(false,service.setFeedBadge(false).get("hide"));
  }
  long course(String title,boolean published){
    jdbc.update("INSERT INTO gcw_courses(year,month,title,published) VALUES(2026,12,?,?)",title,published);
    return jdbc.queryForObject("SELECT id FROM gcw_courses WHERE title=?",Long.class,title);
  }
  void view(long course,double position,boolean completed,String age){
    jdbc.update("INSERT INTO gcw_course_views(course_id,user_id,last_position,completed,last_viewed_at) VALUES(?,?,?,?,"+age+")",course,USER,position,completed);
  }
  @Test void continuationUsesMostRecentPublishedUnfinishedPositivePosition(){
    long old=course("experience-old",true),next=course("experience-next",true),draft=course("experience-draft",false),finished=course("experience-finished",true),zero=course("experience-zero",true);
    view(old,10,false,"NOW(3)-INTERVAL 2 DAY");view(next,42,false,"NOW(3)-INTERVAL 1 DAY");view(draft,55,false,"NOW(3)");view(finished,0,true,"NOW(3)");view(zero,0,false,"NOW(3)");
    var row=(Map<?,?>)service.continueLearning().get("course");assertEquals(next,((Number)row.get("id")).longValue());assertEquals(42,((Number)row.get("position")).intValue());
    jdbc.update("UPDATE gcw_course_views SET completed=1 WHERE user_id=?",USER);assertNull(service.continueLearning().get("course"));
  }
  @Test void courseStatisticsUseRealTemplatesAssignmentsManualAndVideoStates(){
    long id=course("experience-stats",true),manual=course("experience-manual",true),draft=course("experience-stats-draft",false);
    jdbc.update("INSERT INTO gcw_assignment_templates(course_id,title,active) VALUES(?,'active',1),(?,'inactive',0)",id,id);
    jdbc.update("INSERT INTO gcw_posts(user_id,course_id,kind,body) VALUES(?,?,'assignment','my work'),(?,?,'assignment','other work'),(?,?,'post','not work')",USER,id,OTHER,id,USER,id);
    jdbc.update("INSERT INTO gcw_learning_progress(user_id,course_id) VALUES(?,?)",USER,manual);view(id,0,true,"NOW(3)");
    var stats=service.courseStats();var courses=(List<?>)stats.get("courses");
    var row=(Map<?,?>)courses.stream().filter(c->((Number)((Map<?,?>)c).get("id")).longValue()==id).findFirst().orElseThrow();
    assertEquals(1,((Number)row.get("tasks")).intValue());assertEquals(1,((Number)row.get("doneTasks")).intValue());assertEquals(false,row.get("learned"));assertEquals(true,row.get("videoCompleted"));
    assertTrue(((Number)stats.get("learned")).intValue()>=2);
    assertTrue(courses.stream().noneMatch(c->((Number)((Map<?,?>)c).get("id")).longValue()==draft));assertFalse(row.containsKey("percent"));
  }
  @Test void assignmentCountsDoNotDependOnTemplatesOrIncludeHiddenAndOtherPrivateWork(){
    long id=course("experience-no-templates",true),empty=course("experience-empty",true);
    jdbc.update("UPDATE gcw_courses SET assignment='Write your thoughts' WHERE id=?",id);
    jdbc.update("INSERT INTO gcw_posts(user_id,course_id,kind,body,visibility,featured,hidden) VALUES(?,?,'assignment','mine','public',0,0),(?,?,'assignment','partner','public',1,0),(?,?,'assignment','private partner','private',1,0),(?,?,'assignment','hidden partner','public',1,1),(?,?,'assignment','legacy private mine','private',0,0),(?,?,'assignment','hidden mine','public',0,1),(?,?,'post','not assignment','public',0,0)",USER,id,OTHER,id,OTHER,id,OTHER,id,USER,id,USER,id,USER,id);
    var courses=(List<?>)service.courseStats().get("courses");
    var row=(Map<?,?>)courses.stream().filter(c->((Number)((Map<?,?>)c).get("id")).longValue()==id).findFirst().orElseThrow();
    assertEquals(0,((Number)row.get("tasks")).intValue());
    assertEquals(2,((Number)row.get("assignmentCount")).intValue());
    assertEquals(1,((Number)row.get("featuredAssignmentCount")).intValue());
    assertEquals(2,((Number)row.get("doneTasks")).intValue());
    var emptyRow=(Map<?,?>)courses.stream().filter(c->((Number)((Map<?,?>)c).get("id")).longValue()==empty).findFirst().orElseThrow();
    for(String field:List.of("assignmentCount","featuredAssignmentCount","doneTasks"))assertEquals(0,((Number)emptyRow.get(field)).intValue());
    jdbc.update("DELETE FROM gcw_posts WHERE course_id=? AND user_id=? AND body='mine'",id,USER);
    courses=(List<?>)service.courseStats().get("courses");
    row=(Map<?,?>)courses.stream().filter(c->((Number)((Map<?,?>)c).get("id")).longValue()==id).findFirst().orElseThrow();
    assertEquals(1,((Number)row.get("assignmentCount")).intValue());
    assertEquals(1,((Number)row.get("doneTasks")).intValue());
  }
  @Test void pausedIdentityCannotReadOrWriteExperienceAndInvalidPositionsAreRejected(){
    assertThrows(ApiException.class,()->member.courseProgress(1,Double.NaN,false));assertThrows(ApiException.class,()->member.courseProgress(1,-1,false));
    jdbc.update("UPDATE gcw_profiles SET status='paused' WHERE user_id=?",USER);
    assertThrows(ApiException.class,()->service.feedBadge());assertThrows(ApiException.class,()->service.touchFeed());assertThrows(ApiException.class,()->service.setFeedBadge(true));assertThrows(ApiException.class,()->service.courseStats());assertThrows(ApiException.class,()->service.continueLearning());
  }
}
