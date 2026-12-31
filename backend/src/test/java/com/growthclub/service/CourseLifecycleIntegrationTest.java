package com.growthclub.service;

import com.growthclub.common.*;
import com.growthclub.mapper.MemberMapper;
import com.growthclub.media.*;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.*;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password=","spring.datasource.hikari.maximum-pool-size=5"})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class CourseLifecycleIntegrationTest {
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry r){
    String url=System.getenv("GCW_PARITY_DB_URL");if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Isolated local database required");
    r.add("spring.datasource.url",()->url);r.add("spring.datasource.username",()->"gcw_test");r.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired AdminService admin;@Autowired MemberService member;@Autowired ContentDeletionService deletion;@Autowired CourseMedia media;@Autowired JdbcTemplate db;@Autowired MemberMapper mapper;
  static void login(String id,String role){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(id,role.equals("admin")?"admin":"member",role,"Fixture"),null,List.of()));}
  @BeforeEach void setup(){login("1","admin");}
  @AfterEach void close(){SecurityContextHolder.clearContext();}
  long create(){return ((Number)admin.saveCourse(Maps.map("title","Lifecycle fixture","year",2026,"month",12,"sourceType","NONE","published",true)).get("id")).longValue();}
  void remove(long id){var p=deletion.preview("course",String.valueOf(id));deletion.delete("course",String.valueOf(id),Maps.text(p.get("version")));}
  @Test void noVideoPublishesAndCanReceiveVideoLater(){
    long id=create();assertEquals("NONE",Maps.camelMap(mapper.findCourse(id)).get("sourceType"));
    assertTrue(mapper.listPublishedCourses().stream().anyMatch(c->Maps.longValue(c.get("id"))==id));
    admin.saveCourse(Maps.map("id",id,"title","Lifecycle fixture","sourceType","EXTERNAL","url","https://video.example/lesson.mp4","published",true));
    assertEquals("EXTERNAL",Maps.camelMap(mapper.findCourse(id)).get("sourceType"));
    assertThrows(ApiException.class,()->admin.saveCourse(Maps.map("id",id,"title","bad","sourceType","NONE","url","https://video.example/lesson.mp4")));
    assertThrows(ApiException.class,()->admin.saveCourse(Maps.map("title","missing upload","sourceType","UPLOAD","published",true)));
    assertThrows(ApiException.class,()->admin.saveCourse(Maps.map("title","invalid source","sourceType","UNKNOWN","published",true)));
  }
  @Test void deletionPreservesHistoricalWorkProgressAndPointsButPreventsCourseAccess(){
    long id=create();String uid="course-lifecycle-fixture";
    db.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status) VALUES(?,?,?,'member','active')",uid,uid,uid);login(uid,"member");
    long post=((Number)member.upsertPost(null,"学习作业","作业","已提交的内容","public",id,null,"assignment").get("id")).longValue();member.markCourse(id,true);
    int ledger=db.queryForObject("SELECT COUNT(*) FROM gcw_points_ledger WHERE user_id=?",Integer.class,uid);
    db.update("UPDATE gcw_posts SET feedback='保留团队点评' WHERE id=?",post);login("1","admin");remove(id);
    assertNull(mapper.findCourse(id));assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM gcw_learning_progress WHERE user_id=? AND course_id=?",Integer.class,uid,id));
    assertEquals(ledger,db.queryForObject("SELECT COUNT(*) FROM gcw_points_ledger WHERE user_id=?",Integer.class,uid));
    login(uid,"member");var work=member.postById(post);assertEquals(true,work.get("courseDeleted"));assertEquals("Lifecycle fixture",work.get("courseTitle"));assertEquals("保留团队点评",work.get("feedback"));
    assertFalse(mapper.listDoneCourseIds(uid).contains(id));assertThrows(ApiException.class,()->member.markCourse(id,true));assertThrows(ApiException.class,()->media.playback(id,false));
    assertThrows(ApiException.class,()->member.upsertPost(null,"学习作业","新作业","不能再提交","public",id,null,"assignment"));
    login("1","admin");assertThrows(ApiException.class,()->admin.publishCourse(id,true));assertThrows(ApiException.class,()->admin.saveCourse(Maps.map("id",id,"title","restore forbidden","sourceType","NONE")));
  }
  @Test void changedPreviewCannotDeleteAndRepeatedDeleteIsIdempotent(){
    long id=create();var p=deletion.preview("course",String.valueOf(id));db.update("UPDATE gcw_courses SET title='changed' WHERE id=?",id);
    assertEquals("delete_preview_changed",assertThrows(ApiException.class,()->deletion.delete("course",String.valueOf(id),Maps.text(p.get("version")))).getErrorCode());
    remove(id);assertDoesNotThrow(()->remove(id));assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM gcw_media_deletions",Integer.class));
  }
  @Test void memberCannotPreviewOrDeleteCourses(){long id=create();login("member-x","member");assertThrows(ApiException.class,()->deletion.preview("course",String.valueOf(id)));assertThrows(ApiException.class,()->deletion.delete("course",String.valueOf(id),"version"));}
  @Test void noVideoCannotRequestPlaybackAndQaResolverStillRejectsNone(){
    var data=Maps.map("sourceType","NONE");assertFalse(CourseMedia.hasVideo(data));
    assertThrows(ApiException.class,()->media.validate("NONE","","",true));
  }
}
