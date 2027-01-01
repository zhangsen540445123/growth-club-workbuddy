package com.growthclub.publiccontent;

import com.growthclub.common.*;
import com.growthclub.media.CourseMedia;
import com.growthclub.security.AuthPrincipal;
import com.growthclub.service.AdminService;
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

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class PublicCourseIntegrationTest {
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry r){String url=System.getenv("GCW_PARITY_DB_URL");if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Isolated local database required");r.add("spring.datasource.url",()->url);r.add("spring.datasource.username",()->"gcw_test");r.add("spring.datasource.password",()->"gcw_test_only");}
  @Autowired AdminService admin;@Autowired CourseMaterials materials;@Autowired CourseMedia media;@Autowired JdbcTemplate db;
  @AfterEach void close(){SecurityContextHolder.clearContext();}
  void login(){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("1","admin","admin","Fixture"),null,List.of()));}
  long create(boolean published,boolean publicAccess){login();return Maps.longValue(admin.saveCourse(Maps.map("title","Public access fixture","year",2027,"month",1,"sourceType","EXTERNAL","url","https://example.test/video.mp4","published",published,"publicAccess",publicAccess,"assignmentHtml","<p>One</p><p><strong>Two</strong></p>","attachments",List.of())).get("id"));}
  @Test void onlyPublishedExplicitlyPublicCoursesHaveAnonymousDetailsAndPlayback(){
    long visible=create(true,true),privateId=create(true,false),draft=create(false,true);SecurityContextHolder.clearContext();
    assertEquals(visible,materials.publicCourse(visible).get("courseId"));assertTrue(Maps.text(materials.publicCourse(visible).get("assignmentHtml")).contains("<strong>"));
    assertEquals("https://example.test/video.mp4",media.publicPlayback(visible).get("url"));
    for(long id:new long[]{privateId,draft}){assertThrows(ApiException.class,()->materials.publicCourse(id));assertThrows(ApiException.class,()->media.publicPlayback(id));}
    db.update("UPDATE gcw_courses SET public_access=0 WHERE id=?",visible);assertThrows(ApiException.class,()->materials.publicCourse(visible));assertThrows(ApiException.class,()->media.publicPlayback(visible));
  }
  @Test void attachmentsRequireAssociationAndAreRevokedWithTheCourse(){
    long id=create(true,true);db.update("INSERT INTO gcw_files(owner_user_id,kind,storage_path,access_key,visibility,content_type) VALUES('course-materials:admin:1','document','fixture/course-material','public-course-fixture','private','application/pdf')");
    long file=db.queryForObject("SELECT id FROM gcw_files WHERE access_key='public-course-fixture'",Long.class);materials.save(id,List.of(Maps.map("id",file,"name","模板.pdf")));
    SecurityContextHolder.clearContext();assertEquals(file,materials.file(id,file,true).get("id"));assertEquals(1,materials.attachments(id).size());
    assertThrows(ApiException.class,()->materials.file(id,file+1,true));db.update("UPDATE gcw_courses SET public_access=0 WHERE id=?",id);assertThrows(ApiException.class,()->materials.file(id,file,true));assertEquals(file,materials.file(id,file,false).get("id"));
    db.update("UPDATE gcw_courses SET published=0 WHERE id=?",id);assertThrows(ApiException.class,()->materials.file(id,file,false));
  }
}
