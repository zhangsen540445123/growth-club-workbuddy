package com.growthclub.service;

import com.growthclub.common.ApiException;
import com.growthclub.common.Maps;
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
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class PostDiscoveryIntegrationTest {
  static final String USER="post-discovery-fixture",OTHER="post-discovery-other";
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry){
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Requires isolated local database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired MemberService service;
  @Autowired MemberMapper mapper;
  @Autowired AdminService admin;
  @Autowired com.growthclub.member.MemberController controller;
  @BeforeEach void login(){
    for(String uid:List.of(USER,OTHER))jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status) VALUES(?,?,?,'member','active')",uid,uid,uid);
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(USER,"member","member","Fixture"),null,List.of()));
  }
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  long post(String uid,String title,String body,String visibility,boolean hidden){
    var row=Maps.map("userId",uid,"ownerName",uid,"tag","discovery-tag","title",title,"body",body,"visibility",visibility,"kind","post","imagePath",null,"courseId",null);
    mapper.insertPost(row);long id=((Number)row.get("id")).longValue();
    jdbc.update("UPDATE gcw_posts SET hidden=? WHERE id=?",hidden,id);return id;
  }
  @SuppressWarnings("unchecked") List<Map<String,Object>> search(String query,int limit){return (List<Map<String,Object>>)service.searchPosts(query,limit).get("items");}
  @Test void searchAndDeepLinkReachBeyondInitialThreeHundred(){
    long old=post(OTHER,"discovery-ancient","old body","public",false);
    jdbc.update("UPDATE gcw_posts SET created_at='2001-01-01' WHERE id=?",old);
    List<Object[]> batch=new ArrayList<>();
    for(int i=0;i<305;i++)batch.add(new Object[]{OTHER,OTHER,"recent "+i});
    jdbc.batchUpdate("INSERT INTO gcw_posts(user_id,owner_name,body) VALUES(?,?,?)",batch);
    assertFalse(mapper.listMemberPosts(USER,300,0).stream().anyMatch(p->((Number)p.get("id")).longValue()==old));
    assertEquals(old,((Number)search("discovery-ancient",50).getFirst().get("id")).longValue());
    assertEquals("old body",service.postById(old).get("body"));
  }
  @Test void searchAndLookupUseIdenticalPrivateAndHiddenRules(){
    long ownPrivate=post(USER,"discovery-private","body","private",true);
    long otherPrivate=post(OTHER,"discovery-private","body","private",false);
    long otherHidden=post(OTHER,"discovery-private","body","public",true);
    var items=search("discovery-private",100);assertEquals(1,items.size());assertEquals(ownPrivate,((Number)items.getFirst().get("id")).longValue());
    assertEquals(true,service.postById(ownPrivate).get("private"));
    assertThrows(ApiException.class,()->service.postById(otherPrivate));assertThrows(ApiException.class,()->service.postById(otherHidden));
  }
  @Test void searchCoversAuthorAndTagAndKeepsCompleteProjection(){
    long id=post(OTHER,"plain","plain body","public",false);
    mapper.insertComment(Maps.map("postId",id,"userId",USER,"authorName","Fixture","body","reply","toName",null));
    assertEquals(1,search("discovery-tag",50).size());
    var row=search(OTHER,50).getFirst();assertNotNull(row.get("ownerTag"));assertEquals(1,((List<?>)row.get("replies")).size());
  }
  @Test void queryIsLiteralAndBlankDoesNotDumpHistory(){
    post(OTHER,"discovery-100%_literal","text","public",false);post(OTHER,"discovery-other","text","public",false);
    assertEquals(1,search("100%_literal",50).size());assertTrue(search("' OR 1=1 --",50).isEmpty());assertTrue(search(" ",50).isEmpty());
    assertThrows(ApiException.class,()->search("a".repeat(201),50));
  }
  @Test void limitAndActiveMembershipAreEnforced(){
    for(int i=0;i<3;i++)post(OTHER,"discovery-limit","body","public",false);
    assertEquals(1,search("discovery-limit",0).size());
    jdbc.update("UPDATE gcw_profiles SET status='paused' WHERE user_id=?",USER);
    assertThrows(ApiException.class,()->search("discovery-limit",50));assertThrows(ApiException.class,()->service.postById(1));
  }
  void operator(){
    jdbc.update("UPDATE gcw_profiles SET role='operator',custom_tag='Fixture coach' WHERE user_id=?",USER);
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(USER,"member","operator","Fixture"),null,List.of()));
    jdbc.update("UPDATE gcw_role_permissions SET enabled=0 WHERE role='operator'");
  }
  @Test void moderationMenuUsesSpecificPermissionsAndKeepsAnAudit(){
    long id=post(OTHER,"moderation","body","public",false);operator();
    assertThrows(ApiException.class,()->controller.moderate(id,Map.of("pinned",true)));
    mapper.upsertPermission("operator","pin_post",1);controller.moderate(id,Map.of("pinned",true));
    assertEquals(true,com.growthclub.common.Maps.flag(mapper.findPost(id).get("pinned")));
    assertThrows(ApiException.class,()->controller.moderate(id,Map.of("hidden",true)));
    mapper.upsertPermission("operator","moderate_post",1);controller.moderate(id,Map.of("hidden",true));
    assertEquals(true,com.growthclub.common.Maps.flag(mapper.findPost(id).get("hidden")));
    assertTrue(com.growthclub.common.Maps.flag(mapper.findPost(id).get("pinned")));
    assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs WHERE actor_id=? AND action='set_post' AND target_id=?",Integer.class,USER,String.valueOf(id)));
  }
  @Test void moderationCannotWriteUnknownKeysInvalidTagsOrPausedIdentities(){
    long id=post(OTHER,"moderation-invalid","body","public",false);operator();mapper.upsertPermission("operator","moderate_post",1);
    assertThrows(ApiException.class,()->controller.moderate(id,Map.of("body","replacement")));
    assertThrows(ApiException.class,()->admin.setPost(id,Map.of("unknown",true)));
    assertThrows(ApiException.class,()->controller.moderate(id,Map.of("tag","nonexistent-fixture-tag")));
    assertThrows(ApiException.class,()->admin.setPost(id,Map.of("visibility","everyone")));
    assertEquals("body",mapper.findPost(id).get("body"));
    jdbc.update("UPDATE gcw_profiles SET status='paused' WHERE user_id=?",USER);
    assertThrows(ApiException.class,()->controller.moderate(id,Map.of("hidden",true)));
  }
  @Test void memberCannotModerateAndOfficialContentCannotBeEditedOrDeleted(){
    long id=post(USER,"official-protected","body","public",false);
    assertThrows(ApiException.class,()->controller.moderate(id,Map.of("pinned",true)));
    jdbc.update("UPDATE gcw_posts SET kind='official' WHERE id=?",id);
    assertThrows(ApiException.class,()->service.deletePost(id));
    assertThrows(ApiException.class,()->service.upsertPost(id,"tag","changed","changed","public",null,null,"post"));
    assertEquals("body",mapper.findPost(id).get("body"));
  }
  long assignmentCourse(){
    jdbc.update("INSERT INTO gcw_courses(year,month,title,published) VALUES(2026,12,'assignment-public-fixture',1)");
    return jdbc.queryForObject("SELECT id FROM gcw_courses WHERE title='assignment-public-fixture'",Long.class);
  }
  @Test void newAssignmentIsPublicEvenWhenAnOldClientRequestsPrivate(){
    long course=assignmentCourse();
    long id=((Number)service.upsertPost(null,"作业打卡","Course","My work","private",course,null,"assignment").get("id")).longValue();
    assertEquals("public",mapper.findPost(id).get("visibility"));
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(OTHER,"member","member","Other"),null,List.of()));
    assertEquals(false,service.postById(id).get("private"));
    assertTrue(mapper.listMemberPosts(OTHER,300,0).stream().anyMatch(p->((Number)p.get("id")).longValue()==id));
  }
  @Test void editingAnExistingPrivateAssignmentPublishesItUsingStoredKind(){
    for(String suppliedKind:List.of("assignment","post")){
      long id=post(USER,"Legacy work "+suppliedKind,"Before","private",false);
      jdbc.update("UPDATE gcw_posts SET kind='assignment' WHERE id=?",id);
      service.upsertPost(id,"作业打卡","Course","Updated work","private",null,null,suppliedKind);
      assertEquals("public",mapper.findPost(id).get("visibility"));
      assertEquals("assignment",mapper.findPost(id).get("kind"));
      assertEquals("Updated work",mapper.findPost(id).get("body"));
    }
  }
  @Test void normalPostsKeepPrivateVisibilityAndUntouchedLegacyWorkStaysPrivate(){
    long legacy=post(USER,"Untouched work","Before","private",false);
    jdbc.update("UPDATE gcw_posts SET kind='assignment' WHERE id=?",legacy);
    long id=((Number)service.upsertPost(null,"随手记","Private post","Before","private",null,null,"post").get("id")).longValue();
    assertEquals("private",mapper.findPost(id).get("visibility"));
    service.upsertPost(id,"随手记","Private post","After","private",null,null,"post");
    assertEquals("private",mapper.findPost(id).get("visibility"));
    assertEquals("private",mapper.findPost(legacy).get("visibility"));
  }
  @Test void assignmentVisibilityChangeDoesNotBypassOwnership(){
    long id=post(OTHER,"Other work","Before","private",false);
    jdbc.update("UPDATE gcw_posts SET kind='assignment' WHERE id=?",id);
    assertThrows(ApiException.class,()->service.upsertPost(id,"作业打卡","Course","Changed","public",null,null,"assignment"));
    assertEquals("private",mapper.findPost(id).get("visibility"));
    assertEquals("Before",mapper.findPost(id).get("body"));
  }
  @Test @SuppressWarnings("unchecked") void richTeamNotesRoundTripThroughAdminSearchAndMemberProjection(){
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("1","admin","admin","Admin"),null,List.of()));
    long id=((Number)admin.teamPost("rich-discovery-note","ignored","<h1>今日思考</h1><p><strong>行动胜过空想</strong></p><ul><li>先做一小步</li></ul>",false).get("id")).longValue();
    assertTrue(mapper.findPost(id).get("bodyHtml").toString().contains("<h1>"));
    assertTrue(admin.adminPostProjection(100,false).stream().anyMatch(p->Objects.equals(p.get("id"),id)&&p.get("bodyHtml")!=null));
    admin.setPost(id,Map.of("bodyHtml","<h2>新的标题</h2><p><strong>新的重点</strong></p>"));
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(USER,"member","member","Fixture"),null,List.of()));
    var detail=service.postById(id);assertEquals("新的标题\n新的重点",detail.get("body"));assertNotNull(detail.get("bodyNodes"));
    assertEquals("h2",((List<Map<String,Object>>)detail.get("bodyNodes")).getFirst().get("name"));
    assertTrue(search("新的重点",20).stream().anyMatch(p->Objects.equals(p.get("id"),id)&&p.get("bodyNodes")!=null));
    assertTrue(service.postProjection(mapper.listMemberPosts(USER,100,0),USER).stream().anyMatch(p->Objects.equals(p.get("id"),id)&&p.get("bodyNodes")!=null));
  }
  @Test @SuppressWarnings("unchecked") void authoredNoticesFeedbackAndQuestionsUseIdentityTags(){
    jdbc.update("UPDATE gcw_profiles SET role='operator',custom_tag='Fixture coach' WHERE user_id=?",OTHER);
    jdbc.update("INSERT INTO gcw_announcements(title,body,published,created_by) VALUES('discovery-notice','notice',1,?)",OTHER);
    jdbc.update("INSERT INTO gcw_growth_feedback(user_id,title,body,status,author_id,published_at) VALUES(?,'discovery-feedback','feedback','published',?,NOW(3))",USER,OTHER);
    var cfg=(Map<String,Object>)service.myState().get("config");
    var notices=(List<Map<String,Object>>)cfg.get("notices");
    assertEquals("Fixture coach",notices.stream().filter(n->"discovery-notice".equals(n.get("title"))).findFirst().orElseThrow().get("authorTag"));
    var feedback=(List<Map<String,Object>>)cfg.get("feedbackHistory");
    assertEquals("Fixture coach",feedback.getFirst().get("authorTag"));assertEquals(OTHER,feedback.getFirst().get("authorName"));
  }
}
