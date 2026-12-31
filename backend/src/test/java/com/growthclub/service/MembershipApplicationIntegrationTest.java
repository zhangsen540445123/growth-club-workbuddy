package com.growthclub.service;

import com.growthclub.auth.*;
import com.growthclub.common.*;
import com.growthclub.mapper.IdentityMapper;
import com.growthclub.security.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class MembershipApplicationIntegrationTest {
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry){
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired IdentityMapper identities;
  @Autowired MembershipApplicationService service;
  @Autowired MemberService members;
  @Autowired AuthService auth;
  @Autowired JwtService jwt;
  @Autowired AdminService admin;
  @MockitoBean WeChatClient wechat;
  @BeforeEach void login(){asAdmin();}
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  void asAdmin(){as("1","admin","admin");}
  void as(String id,String type,String role){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(id,type,role,"Test reviewer"),null,List.of()));}
  String pending(String openid){identities.upsertWechatIdentity(openid,null,"Applicant",null);return jwt.issue(new AuthPrincipal(openid,"wechat_pending","pending","Applicant"));}
  Map<String,Object> input(String key){return Map.of("displayName","海外会员","reason","居住海外，没有可用的大陆手机号。","contactHint","member@example.test","requestKey",key);}
  Map<String,Object> submit(String openid){return service.submit(pending(openid),input("first"));}
  Map<String,Object> approve(long id,long version){return service.review(id,Map.of("version",version,"decision","APPROVED","joinedYear",2024,"rights","年度会员"));}
  long id(Map<String,Object> row){return Maps.longValue(row.get("id"));}

  @Test void approvalCreatesCompleteMemberWithoutInventingPhone(){
    String openid="manual-approve";var application=submit(openid);
    var result=approve(id(application),0);String uid=Maps.text(result.get("memberUserId"));
    assertEquals("APPROVED",result.get("status"));
    var profile=identities.findProfileByUserId(uid);
    assertNull(profile.get("contact"));assertEquals("MANUAL_REVIEW",profile.get("membershipMethod"));assertEquals(2024,profile.get("joinedYear"));
    assertEquals(uid,identities.findWechatIdentity(openid).get("userId"));assertEquals(0,identities.countVerifiedPhone(openid));
    when(wechat.exchangeCode("approval")).thenReturn(new WeChatClient.Session(openid,null));
    var login=auth.wechatLogin("approval",null,null);assertNotNull(login.get("token"));assertEquals(false,login.get("phoneVerified"));
    as(uid,"member","member");assertDoesNotThrow(members::requireActiveMember);assertEquals("MANUAL_REVIEW",members.identity().get("membershipMethod"));
    var state=members.myState();assertNotNull(state.get("profile"));assertEquals(false,((Map<?,?>)state.get("profile")).get("phoneVerified"));
    verify(wechat,never()).getPhoneNumber(anyString());
  }
  @Test void rejectionWithdrawalAndResubmissionKeepHistory(){
    String token=pending("manual-history");var first=service.submit(token,input("a"));
    service.review(id(first),Map.of("version",0,"decision","REJECTED","rejectionReason","请补充报名姓名"));
    var second=service.submit(token,input("b"));service.withdraw(token,id(second),0);
    var third=service.submit(token,input("c"));assertEquals("PENDING",third.get("status"));
    assertEquals(3,((List<?>)service.current(token).get("history")).size());assertEquals(false,service.current(token).get("canApply"));
  }
  @Test void repeatedRequestsAreIdempotentButChangedPayloadIsRejected(){
    String token=pending("manual-repeat");var first=service.submit(token,input("repeat"));
    assertEquals(id(first),id(service.submit(token,input("repeat"))));
    var altered=new HashMap<>(input("repeat"));altered.put("reason","changed");assertThrows(ApiException.class,()->service.submit(token,altered));
    assertThrows(ApiException.class,()->service.submit(token,input("other")));
    approve(id(first),0);approve(id(first),0);
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_notifications WHERE user_id=? AND title='会员申请已通过'",Integer.class,WechatUserIds.fromOpenid("manual-repeat")));
    assertThrows(ApiException.class,()->service.withdraw(token,id(first),0));
  }
  @Test void linkingRosterRetainsBenefitsButNeverTreatsItsPhoneAsVerified(){
    var row=MemberInvites.create(identities,jdbc,"名册姓名","member",2021,null,"原会员权益","13900009981");
    var application=submit("manual-roster");
    var result=service.review(id(application),Map.of("version",0,"decision","APPROVED","inviteId",row.get("id")));
    var profile=identities.findProfileByUserId(Maps.text(result.get("memberUserId")));
    assertEquals(row.get("member_no"),profile.get("memberNo"));assertEquals("名册姓名",profile.get("displayName"));assertEquals(2021,profile.get("joinedYear"));assertEquals("原会员权益",profile.get("rights"));assertNull(profile.get("contact"));
    assertThrows(ApiException.class,()->service.review(id(submit("manual-roster-second")),Map.of("version",0,"decision","APPROVED","inviteId",row.get("id"))));
  }
  @Test void permissionsOwnershipValidationAndStaleVersionAreEnforced(){
    String token=pending("manual-guards");var first=service.submit(token,input("valid"));
    assertThrows(ApiException.class,()->service.withdraw(pending("someone-else"),id(first),0));
    assertThrows(ApiException.class,()->service.withdraw(token,id(first),2));
    assertThrows(ApiException.class,()->new MembershipApplicationController(service).withdraw(id(first),new MembershipApplicationController.WithdrawRequest(token,null)));
    assertThrows(ApiException.class,()->service.review(id(first),Map.of("version",2,"decision","APPROVED")));
    assertThrows(ApiException.class,()->service.review(id(first),Map.of("decision","APPROVED")));
    assertThrows(ApiException.class,()->service.review(id(first),Map.of("version",0,"decision","REJECTED","rejectionReason"," ")));
    assertThrows(ApiException.class,()->service.submit(pending("manual-length"),Map.of("displayName","a","reason","x".repeat(1001),"requestKey","a")));
    as("unprivileged","member","member");assertThrows(ApiException.class,()->service.list("", "",1,20));assertThrows(ApiException.class,()->approve(id(first),0));
    as("reviewer","admin","assistant");jdbc.update("INSERT INTO gcw_role_permissions(role,perm_key,enabled) VALUES('assistant','manage_members',1) ON DUPLICATE KEY UPDATE enabled=1");
    jdbc.update("INSERT INTO gcw_role_permissions(role,perm_key,enabled) VALUES('assistant','manage_invites',0) ON DUPLICATE KEY UPDATE enabled=0");
    assertDoesNotThrow(()->service.list("PENDING","",1,20));assertThrows(ApiException.class,()->service.candidates(""));
  }
  @Test void disabledMemberCannotObtainAnotherMembership(){
    String token=pending("manual-disabled");var first=service.submit(token,input("a"));var reviewed=approve(id(first),0);
    jdbc.update("UPDATE gcw_profiles SET status='paused' WHERE user_id=?",reviewed.get("memberUserId"));
    assertEquals("membership_restricted",service.current(token).get("blockedReason"));assertThrows(ApiException.class,()->service.submit(token,input("b")));
    when(wechat.exchangeCode("disabled")).thenReturn(new WeChatClient.Session("manual-disabled",null));
    assertFalse(auth.wechatLogin("disabled",null,null).containsKey("token"));
  }
  @Test void phoneClaimClosesPendingAndPreventsASecondApproval(){
    var application=submit("manual-phone");service.closeForPhone("manual-phone","phone-member");
    assertEquals("CLOSED",service.detail(id(application)).get("status"));assertThrows(ApiException.class,()->approve(id(application),0));
  }
  @Test void phoneBindingKeepsManualMemberNumberAndHistory(){
    var application=submit("manual-phone-later");String uid=Maps.text(approve(id(application),0).get("memberUserId"));var before=identities.findProfileByUserId(uid);
    when(wechat.getPhoneNumber("phone-code")).thenReturn("13900009982");as(uid,"member","member");
    members.updateMyPhone("phone-code");var after=identities.findProfileByUserId(uid);
    assertEquals(before.get("memberNo"),after.get("memberNo"));assertEquals("13900009982",after.get("contact"));assertEquals(1,identities.countVerifiedPhoneForUser(uid));assertEquals("MANUAL_REVIEW",after.get("membershipMethod"));
  }
  @Test void backupRoundTripPreservesIdentityAndRejectsIncompleteOrOldBackups(){
    var application=submit("manual-backup");String uid=Maps.text(approve(id(application),0).get("memberUserId"));
    Map<String,Object> backup=admin.exportBackup();assertEquals("2.11",backup.get("schemaVersion"));
    var old=new HashMap<>(backup);old.put("schemaVersion","2.10");assertThrows(ApiException.class,()->admin.restoreBackup(old));
    jdbc.update("UPDATE gcw_profiles SET display_name='changed' WHERE user_id=?",uid);
    assertDoesNotThrow(()->admin.restoreBackup(backup));
    assertEquals(uid,identities.findWechatIdentity("manual-backup").get("userId"));assertEquals("APPROVED",service.detail(id(application)).get("status"));
    assertEquals("海外会员",identities.findProfileByUserId(uid).get("displayName"));
  }
  @Test void oldBackupCannotIntroduceManualProfilesWithoutIdentityTables(){
    Map<String,Object> backup=new HashMap<>(admin.exportBackup());backup.put("schemaVersion","2.10");
    Map<String,Object> tables=new HashMap<>((Map<String,Object>)backup.get("tables"));
    for(String table:List.of("gcw_wechat_identities","gcw_verified_phone_identities","gcw_membership_applications"))tables.remove(table);
    tables.put("gcw_profiles",List.of(Map.of("user_id","orphan-manual","membership_method","MANUAL_REVIEW")));
    backup.put("tables",tables);
    ApiException error=assertThrows(ApiException.class,()->admin.restoreBackup(backup));
    assertEquals("membership_backup_required",error.getErrorCode());
  }
  @Test @org.springframework.transaction.annotation.Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  void concurrentSubmissionAndReviewDoNotDuplicateMembership() throws Exception {
    String openid="manual-concurrency-"+UUID.randomUUID(),token=pending(openid);
    try(var executor=Executors.newFixedThreadPool(2)){
      var start=new CountDownLatch(1);List<Future<Map<String,Object>>> submitted=new ArrayList<>();
      for(int i=0;i<2;i++)submitted.add(executor.submit(()->{start.await();return service.submit(token,input("same-request"));}));
      start.countDown();long applicationId=id(submitted.get(0).get(20,TimeUnit.SECONDS));assertEquals(applicationId,id(submitted.get(1).get(20,TimeUnit.SECONDS)));
      var reviews=new ArrayList<Future<Map<String,Object>>>();for(int i=0;i<2;i++)reviews.add(executor.submit(()->{asAdmin();try{return approve(applicationId,0);}finally{logout();}}));
      assertEquals(reviews.get(0).get(20,TimeUnit.SECONDS).get("memberUserId"),reviews.get(1).get(20,TimeUnit.SECONDS).get("memberUserId"));
      assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_profiles WHERE user_id=?",Integer.class,WechatUserIds.fromOpenid(openid)));
    }finally{
      String uid=WechatUserIds.fromOpenid(openid);
      for(Long applicationId:jdbc.queryForList("SELECT id FROM gcw_membership_applications WHERE openid=?",Long.class,openid))
        jdbc.update("DELETE FROM gcw_audit_logs WHERE target_table='gcw_membership_applications' AND target_id=?",String.valueOf(applicationId));
      jdbc.update("DELETE FROM gcw_notifications WHERE user_id=?",uid);jdbc.update("DELETE FROM gcw_member_invites WHERE bound_user_id=?",uid);jdbc.update("DELETE FROM gcw_profiles WHERE user_id=?",uid);jdbc.update("DELETE FROM gcw_membership_applications WHERE openid=?",openid);jdbc.update("DELETE FROM gcw_wechat_identities WHERE openid=?",openid);
    }
  }
}
