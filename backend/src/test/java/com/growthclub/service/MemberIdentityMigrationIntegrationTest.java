package com.growthclub.service;

import com.growthclub.auth.*;
import com.growthclub.common.*;
import com.growthclub.mapper.IdentityMapper;
import com.growthclub.mapper.FileMapper;
import com.growthclub.security.*;
import com.growthclub.storage.StorageService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties={"app.admin.password=","app.storage.upload-path=D:/ai-temp/gcw-v027-upgrade/migration-uploads"})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
class MemberIdentityMigrationIntegrationTest {
  static final String OLD="migration-old-fixture",OPENID="migration-new-openid",NEW=WechatUserIds.fromOpenid(OPENID);
  static final String OLD_PHONE="13900009601",NEW_PHONE="13900009602";
  static final List<String> TABLES=List.of("gcw_qa_feedback","gcw_post_likes","gcw_post_comments","gcw_post_bookmarks","gcw_answers","gcw_weekly_reviews","gcw_activity_log","gcw_badge_boxes","gcw_course_view_events","gcw_course_views","gcw_growth_feedback","gcw_learning_progress","gcw_notifications","gcw_points_ledger","gcw_user_badges","gcw_posts","gcw_questions","gcw_user_prefs");
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry){
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired IdentityMapper identities;
  @Autowired FileMapper files;
  @Autowired MemberIdentityMigrationService migration;
  @Autowired VerifiedPhoneService verifications;
  @Autowired AuthService auth;
  @Autowired MemberService member;
  @Autowired com.growthclub.qa.QaService qa;
  @Autowired StorageService storage;
  @Autowired CurrentIdentityResolver resolver;
  @Autowired JwtService jwt;
  @Autowired PlatformTransactionManager manager;
  @MockitoBean WeChatClient wechat;
  @MockitoSpyBean AuditService audit;
  long course,post,question,round;
  Map<String,Object> file;
  static void login(String id,String type,String role){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(id,type,role,"Migration fixture"),null,List.of()));}
  @BeforeEach void setup(){
    cleanup();login("1","admin","admin");
    jdbc.update("INSERT INTO gcw_member_groups(group_no,name,assistant_user_id) VALUES(9991,'Migration fixture',?)",OLD);
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status,joined_year,member_year,contact,group_no,archive) VALUES(?,'MIGRATION-MEMBER','Migration fixture','member','active',2020,2025,?,9991,JSON_OBJECT('letter','keep my archive'))",OLD,OLD_PHONE);
    jdbc.update("INSERT INTO gcw_member_invites(code,member_no,display_name,contact,status,bound_user_id,member_year) VALUES('MIGRATION-INVITE','MIGRATION-MEMBER','Migration fixture',?,'bound',?,2025)",OLD_PHONE,OLD);
    jdbc.update("INSERT INTO gcw_wechat_identities(openid,user_id) VALUES('migration-old-openid',?),(?,NULL)",OLD,OPENID);
    jdbc.update("INSERT INTO sys_admin_users(username,password_hash,display_name,role,status,linked_profile_user_id) VALUES('migration-linked-admin','fixture-placeholder-not-login','Migration fixture','assistant','active',?)",OLD);
    jdbc.update("INSERT INTO gcw_courses(year,month,title,created_by) VALUES(2026,12,'Migration fixture',?)",OLD);
    course=jdbc.queryForObject("SELECT id FROM gcw_courses WHERE title='Migration fixture'",Long.class);
    jdbc.update("INSERT INTO gcw_posts(user_id,owner_name,title,body,feedback,feedback_by) VALUES(?,'Migration fixture','Migration fixture','keep my post','keep feedback',?)",OLD,OLD);
    post=jdbc.queryForObject("SELECT id FROM gcw_posts WHERE user_id=?",Long.class,OLD);
    jdbc.update("INSERT INTO gcw_questions(user_id,body) VALUES(?,'keep question')",OLD);
    question=jdbc.queryForObject("SELECT id FROM gcw_questions WHERE user_id=?",Long.class,OLD);
    jdbc.update("INSERT INTO gcw_qa_feedback(question_id,user_id,inspired) VALUES(?,?,1)",question,OLD);
    jdbc.update("INSERT INTO gcw_qa_events(event_key,target_user_id,title,target_type,target_id) VALUES('migration-fixture',?,'Migration fixture','qa_question',?)",OLD,String.valueOf(question));
    jdbc.update("INSERT INTO gcw_qa_rounds(year,issue,title,opens_at,closes_at,enabled,created_by) VALUES(2199,9999,'Migration fixture',CONVERT_TZ(UTC_TIMESTAMP(),'+00:00','+08:00')-INTERVAL 1 HOUR,CONVERT_TZ(UTC_TIMESTAMP(),'+00:00','+08:00')+INTERVAL 1 HOUR,1,'fixture')");
    round=jdbc.queryForObject("SELECT id FROM gcw_qa_rounds WHERE title='Migration fixture'",Long.class);
    jdbc.update("INSERT INTO gcw_answers(question_id,user_id,body) VALUES(?,?,'keep answer')",question,OLD);
    jdbc.update("INSERT INTO gcw_post_likes(post_id,user_id) VALUES(?,?)",post,OLD);
    jdbc.update("INSERT INTO gcw_post_bookmarks(post_id,user_id) VALUES(?,?)",post,OLD);
    jdbc.update("INSERT INTO gcw_post_comments(post_id,user_id,body) VALUES(?,?,'keep comment')",post,OLD);
    jdbc.update("INSERT INTO gcw_weekly_reviews(user_id,week_start,answers,post_id) VALUES(?,'2026-12-14',JSON_ARRAY('keep review'),?)",OLD,post);
    jdbc.update("INSERT INTO gcw_learning_progress(user_id,course_id) VALUES(?,?)",OLD,course);
    jdbc.update("INSERT INTO gcw_course_views(user_id,course_id,last_position,watched_seconds) VALUES(?,?,42,50)",OLD,course);
    jdbc.update("INSERT INTO gcw_course_view_events(user_id,course_id,duration_seconds) VALUES(?,?,50)",OLD,course);
    jdbc.update("INSERT INTO gcw_growth_feedback(user_id,body,author_id) VALUES(?,'keep growth feedback',?)",OLD,OLD);
    jdbc.update("INSERT INTO gcw_notifications(user_id,title) VALUES(?,'keep notification')",OLD);
    jdbc.update("INSERT INTO gcw_points_ledger(user_id,kind,ref_id,points,day) VALUES(?,'review','migration-fixture',5,CURRENT_DATE())",OLD);
    jdbc.update("INSERT INTO gcw_badges VALUES('migration-fixture','Migration fixture',NULL,'spark',0,'manual',1,0,1)");
    jdbc.update("INSERT INTO gcw_user_badges(user_id,badge_key) VALUES(?,'migration-fixture')",OLD);
    jdbc.update("INSERT INTO gcw_badge_boxes(user_id,badge_key) VALUES(?,'migration-fixture')",OLD);
    jdbc.update("INSERT INTO gcw_activity_log(user_id,kind) VALUES(?,'review')",OLD);
    jdbc.update("INSERT INTO gcw_user_prefs(user_id,hide_feed_badge,last_seen_feed_at) VALUES(?,1,'2026-12-01')",OLD);
    jdbc.update("INSERT INTO gcw_announcements(title,created_by,audience,audience_ref,published) VALUES('Migration fixture',?,'member',?,1)",OLD,OLD);
    jdbc.update("INSERT INTO gcw_app_config VALUES('migration-fixture',JSON_OBJECT(),?,NOW(3))",OLD);
    jdbc.update("INSERT INTO gcw_audit_logs(actor_id,actor_name,action,target_id) VALUES(?,'Historical fixture','historical',?)",OLD,OLD);
    file=storage.store(OLD,new MockMultipartFile("file","keep-avatar.png","image/png","migration-avatar-bytes".getBytes(StandardCharsets.UTF_8)),"public");
    jdbc.update("UPDATE gcw_profiles SET avatar=? WHERE user_id=?",file.get("path"),OLD);
  }
  @AfterEach void cleanup(){
    reset(audit);
    jdbc.update("DELETE FROM gcw_qa_events WHERE event_key='migration-fixture' OR round_id IN (SELECT id FROM gcw_qa_rounds WHERE title='Migration fixture')");
    jdbc.update("DELETE FROM gcw_qa_rounds WHERE title='Migration fixture'");
    for(String table:TABLES)jdbc.update("DELETE FROM "+table+" WHERE user_id IN (?,?)",OLD,NEW);
    jdbc.update("DELETE FROM gcw_files WHERE owner_user_id IN (?,?)",OLD,NEW);
    jdbc.update("DELETE FROM gcw_announcements WHERE title='Migration fixture'");
    jdbc.update("DELETE FROM gcw_courses WHERE title='Migration fixture'");
    jdbc.update("DELETE FROM gcw_app_config WHERE gcw_app_config.key='migration-fixture'");
    jdbc.update("DELETE FROM gcw_badges WHERE gcw_badges.key='migration-fixture'");
    jdbc.update("DELETE FROM sys_admin_users WHERE username='migration-linked-admin'");
    jdbc.update("DELETE FROM gcw_member_invites WHERE code='MIGRATION-INVITE'");
    jdbc.update("DELETE FROM gcw_profiles WHERE user_id IN (?,?)",OLD,NEW);
    jdbc.update("DELETE FROM gcw_member_groups WHERE group_no=9991");
    jdbc.update("DELETE FROM gcw_wechat_identities WHERE openid IN ('migration-old-openid',?)",OPENID);
    jdbc.update("DELETE FROM gcw_verified_phone_identities WHERE phone IN (?,?)",OLD_PHONE,NEW_PHONE);
    jdbc.update("DELETE FROM gcw_audit_logs WHERE actor_id IN (?,?) OR actor_name='Migration fixture'",OLD,NEW);
    SecurityContextHolder.clearContext();
  }
  @Test void movesAllBusinessHistoryAndFileOwnershipAndInvalidatesOldToken() throws Exception {
    verifications.remember(OPENID,NEW_PHONE);
    String oldToken=jwt.issue(new AuthPrincipal(OLD,"member","member","Old"));
    var result=migration.migrate(OLD_PHONE,NEW_PHONE);assertEquals(true,result.get("ok"));
    assertNull(identities.findProfileByUserId(OLD));
    var profile=identities.findProfileByUserId(NEW);assertEquals("MIGRATION-MEMBER",profile.get("memberNo"));assertEquals(2020,profile.get("joinedYear"));assertTrue(profile.get("archive").toString().contains("keep my archive"));
    for(String table:TABLES){assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE user_id=?",Integer.class,OLD));assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE user_id=?",Integer.class,NEW)>0,table);}
    assertEquals(NEW,jdbc.queryForObject("SELECT target_user_id FROM gcw_qa_events WHERE event_key='migration-fixture'",String.class));
    assertEquals(NEW,jdbc.queryForObject("SELECT linked_profile_user_id FROM sys_admin_users WHERE username='migration-linked-admin'",String.class));
    assertEquals(NEW,jdbc.queryForObject("SELECT audience_ref FROM gcw_announcements WHERE title='Migration fixture'",String.class));
    assertEquals(NEW_PHONE,jdbc.queryForObject("SELECT contact FROM gcw_member_invites WHERE code='MIGRATION-INVITE'",String.class));
    assertEquals(1,jdbc.queryForObject("SELECT hide_feed_badge FROM gcw_user_prefs WHERE user_id=?",Integer.class,NEW));
    assertNull(identities.findWechatIdentity("migration-old-openid").get("userId"));assertEquals(NEW,identities.findWechatIdentity(OPENID).get("userId"));
    assertNull(resolver.resolve(jwt.parse(oldToken)));assertNotNull(resolver.resolve(new AuthPrincipal(NEW,"member","member","New")));
    assertEquals(OLD,jdbc.queryForObject("SELECT actor_id FROM gcw_audit_logs WHERE action='historical' AND actor_id=?",String.class,OLD));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs WHERE action='migrate_contact' AND target_id=?",Integer.class,NEW));
    assertEquals(file.get("key"),jdbc.queryForObject("SELECT access_key FROM gcw_files WHERE id=?",String.class,file.get("id")));
    try(var input=storage.load(files.findByAccessKey(Maps.text(file.get("key")))).getInputStream()){
      assertEquals("migration-avatar-bytes",new String(input.readAllBytes(),StandardCharsets.UTF_8));
    }
    login(NEW,"member","member");assertNotNull(member.updateMyAvatar(Maps.text(file.get("path"))).get("avatarUrl"));
  }
  @Test void requiresAdminVerifiedPhoneAndEmptyTarget(){
    login("1","admin","operator");assertThrows(ApiException.class,()->migration.migrate(OLD_PHONE,NEW_PHONE));
    login("1","admin","admin");assertEquals("new_phone_not_signed_in",migration.migrate(OLD_PHONE,NEW_PHONE).get("reason"));
    verifications.remember(OPENID,NEW_PHONE);
    jdbc.update("INSERT INTO gcw_posts(user_id,title,body) VALUES(?,'Unexpected target','must survive')",NEW);
    assertEquals("new_identity_has_data",assertThrows(ApiException.class,()->migration.migrate(OLD_PHONE,NEW_PHONE)).getErrorCode());
    assertNotNull(identities.findProfileByUserId(OLD));assertEquals("must survive",jdbc.queryForObject("SELECT body FROM gcw_posts WHERE user_id=?",String.class,NEW));
  }
  @Test void auditFailureRollsBackEveryMove(){
    verifications.remember(OPENID,NEW_PHONE);
    doThrow(new IllegalStateException("audit disk fixture failure")).when(audit).logRequired(any(),any(),eq("migrate_contact"),any(),any(),any());
    assertThrows(IllegalStateException.class,()->migration.migrate(OLD_PHONE,NEW_PHONE));
    assertNotNull(identities.findProfileByUserId(OLD));assertNull(identities.findProfileByUserId(NEW));
    assertEquals(OLD,jdbc.queryForObject("SELECT user_id FROM gcw_qa_feedback WHERE question_id=?",String.class,question));
    assertEquals(OLD,jdbc.queryForObject("SELECT target_user_id FROM gcw_qa_events WHERE event_key='migration-fixture'",String.class));
    assertEquals(OLD,jdbc.queryForObject("SELECT owner_user_id FROM gcw_files WHERE id=?",String.class,file.get("id")));
    assertEquals(OLD,jdbc.queryForObject("SELECT user_id FROM gcw_posts WHERE id=?",String.class,post));
    assertEquals(OLD,identities.findWechatIdentity("migration-old-openid").get("userId"));assertNull(identities.findWechatIdentity(OPENID).get("userId"));
  }
  @Test void rejectsTargetProfileAndBoundWechatWithoutChangingSource(){
    verifications.remember(OPENID,NEW_PHONE);
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name) VALUES(?,'MIGRATION-TARGET','Existing target')",NEW);
    assertEquals("new_uid_has_profile",assertThrows(ApiException.class,()->migration.migrate(OLD_PHONE,NEW_PHONE)).getErrorCode());
    jdbc.update("DELETE FROM gcw_profiles WHERE user_id=?",NEW);
    identities.bindWechatIdentity(OPENID,"unrelated-existing-identity");
    assertEquals("new_uid_has_profile",assertThrows(ApiException.class,()->migration.migrate(OLD_PHONE,NEW_PHONE)).getErrorCode());
    assertNotNull(identities.findProfileByUserId(OLD));assertEquals(OLD_PHONE,identities.findProfileByUserId(OLD).get("contact"));
  }
  @Test void verifiedPhoneSurvivesUnregisteredLoginRejection(){
    when(wechat.getPhoneNumber("local-fixture-code")).thenReturn(NEW_PHONE);
    String token=jwt.issue(new AuthPrincipal(OPENID,"wechat_pending","pending","Pending"));
    assertEquals("not_registered",assertThrows(ApiException.class,()->auth.bindPhone(token,"local-fixture-code")).getErrorCode());
    assertEquals(OPENID,jdbc.queryForObject("SELECT openid FROM gcw_verified_phone_identities WHERE phone=?",String.class,NEW_PHONE));
    assertNull(identities.findProfileByUserId(NEW));assertEquals(true,migration.migrate(OLD_PHONE,NEW_PHONE).get("ok"));
  }
  @Test void memberWriteWaitingForMigrationCannotRecreateOldOwnedRecords() throws Exception {
    verifications.remember(OPENID,NEW_PHONE);
    var locked=new CountDownLatch(1);var go=new CountDownLatch(1);
    try(var executor=Executors.newFixedThreadPool(2)){
      Future<?> moving=executor.submit(()->{login("1","admin","admin");try{new TransactionTemplate(manager).executeWithoutResult(status->{jdbc.queryForList("SELECT id FROM gcw_qa_control WHERE id=1 FOR UPDATE");identities.lockIdentityChanges();identities.lockProfileContacts();locked.countDown();try{if(!go.await(10,TimeUnit.SECONDS))throw new IllegalStateException("timeout");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}migration.migrate(OLD_PHONE,NEW_PHONE);});}finally{SecurityContextHolder.clearContext();}});
      assertTrue(locked.await(10,TimeUnit.SECONDS));
      Future<String> writing=executor.submit(()->{login(OLD,"member","member");try{qa.submit(Maps.map("roundId",round,"situation","背景","problem","问题","helpText","期待","visibility","public","version",0));return "unexpected success";}catch(ApiException e){return e.getErrorCode();}finally{SecurityContextHolder.clearContext();}});
      go.countDown();moving.get(30,TimeUnit.SECONDS);assertEquals("membership_required",writing.get(30,TimeUnit.SECONDS));
    }
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_questions WHERE user_id=?",Integer.class,OLD));
  }
}
