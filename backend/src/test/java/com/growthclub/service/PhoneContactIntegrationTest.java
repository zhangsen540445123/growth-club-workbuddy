package com.growthclub.service;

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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
class PhoneContactIntegrationTest {
  static final String USER="phone-contact-fixture";
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry) {
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired IdentityMapper identity;
  @Autowired AdminService admin;
  @Autowired PlatformTransactionManager manager;
  static void login(){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("1","admin","admin","Phone fixture"),null,List.of()));}
  @BeforeEach void setup(){
    cleanup();login();
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status,contact) VALUES(?,'PHONE-FIXTURE','Phone fixture','member','active','+86 139-0000-9501')",USER);
  }
  @AfterEach void cleanup(){
    jdbc.update("DELETE FROM gcw_member_invites WHERE display_name='Phone fixture'");
    jdbc.update("DELETE FROM gcw_profiles WHERE user_id=?",USER);
    jdbc.update("DELETE FROM gcw_audit_logs WHERE actor_name='Phone fixture'");
    SecurityContextHolder.clearContext();
  }
  Map<String,Object> invite(String phone){return Maps.map("display_name","Phone fixture","contact",phone);}
  @Test void rejectsNormalizedProfileAndEveryRosterStatus() {
    assertEquals("duplicate_contact_phone",assertThrows(ApiException.class,()->admin.createInvite(invite("13900009501"))).getErrorCode());
    long id=Maps.longValue(admin.createInvite(invite("+86 139-0000-9502")).get("id"));
    assertEquals("13900009502",identity.findInviteById(id).get("contact"));
    for(String status:List.of("pending","bound","revoked")) {
      jdbc.update("UPDATE gcw_member_invites SET status=? WHERE id=?",status,id);
      assertThrows(ApiException.class,()->admin.createInvite(invite("8613900009502")));
    }
  }
  @Test void editingOwnBoundOrRevokedIdentityIsAllowedButAnotherInviteStillConflicts() {
    long id=Maps.longValue(admin.createInvite(invite("13900009502")).get("id"));
    jdbc.update("UPDATE gcw_member_invites SET contact='13900009501',status='bound',bound_user_id=? WHERE id=?",USER,id);
    admin.saveMember(Map.of("user_id",USER,"contact","+86 13900009501"));
    jdbc.update("UPDATE gcw_member_invites SET status='revoked' WHERE id=?",id);
    admin.saveMember(Map.of("user_id",USER,"contact","13900009501","status","active"));
    assertEquals("member",identity.findProfileByUserId(USER).get("role"));
    long other=Maps.longValue(admin.createInvite(invite("13900009503")).get("id"));
    jdbc.update("UPDATE gcw_member_invites SET contact='13900009501' WHERE id=?",other);
    assertThrows(ApiException.class,()->admin.saveMember(Map.of("user_id",USER,"contact","13900009501")));
  }
  @Test void importDetectsNormalizedDuplicatesWithinSameBatch() {
    var result=admin.importMembers(List.of(invite("13900009501"),invite("13900009502"),invite("+86 139-0000-9502")),2026);
    assertEquals(1,result.get("created"));assertEquals(2,((List<?>)result.get("skipped")).size());
  }
  @Test void pendingEditPreservesIdentityAndReleasesOnlyTheOldPhone() {
    long id=Maps.longValue(admin.createInvite(invite("13900009502")).get("id"));
    var before=identity.findInviteById(id);
    admin.updateInvite(id,Map.of("display_name","Phone fixture","contact","+86 139-0000-9503"));
    var after=identity.findInviteById(id);
    assertEquals("13900009503",after.get("contact"));
    for(String key:List.of("id","code","memberNo","role","memberYear","status"))assertEquals(before.get(key),after.get(key),key);
    assertNotNull(admin.createInvite(invite("13900009502")).get("id"));
    assertEquals("duplicate_contact_phone",assertThrows(ApiException.class,()->admin.updateInvite(id,Map.of("contact","13900009501"))).getErrorCode());
    assertEquals("13900009503",identity.findInviteById(id).get("contact"));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs WHERE action='update_invite' AND actor_name='Phone fixture'",Integer.class));
  }
  @Test void claimedInviteCannotBeEditedAndDoesNotChangeBoundProfile() {
    long id=Maps.longValue(admin.createInvite(invite("13900009502")).get("id"));
    new TransactionTemplate(manager).executeWithoutResult(status->{PhoneContacts.lock(identity);assertEquals(1,identity.bindInvite(id,USER));});
    assertEquals("invite_not_pending",assertThrows(ApiException.class,()->admin.updateInvite(id,Map.of("contact","13900009503"))).getErrorCode());
    assertEquals("13900009502",identity.findInviteById(id).get("contact"));
    assertEquals("+86 139-0000-9501",identity.findProfileByUserId(USER).get("contact"));
  }
  @Test void concurrentWritesSeeCommittedOwnerEvenAfterAnOlderSnapshot() throws Exception {
    var ready=new CountDownLatch(2);var start=new CountDownLatch(1);
    try(var executor=Executors.newFixedThreadPool(2)) {
      List<Future<String>> results=new ArrayList<>();
      for(int i=0;i<2;i++)results.add(executor.submit(()->{
        login();
        try {
          new TransactionTemplate(manager).executeWithoutResult(status->{
            jdbc.queryForObject("SELECT COUNT(*) FROM gcw_profiles",Integer.class);ready.countDown();
            try{if(!start.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Start timeout");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
            admin.createInvite(invite("+86 13900009503"));
          });
          return "ok";
        }catch(ApiException e){return e.getErrorCode();}finally{SecurityContextHolder.clearContext();}
      }));
      assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();
      var outcomes=List.of(results.get(0).get(30,TimeUnit.SECONDS),results.get(1).get(30,TimeUnit.SECONDS));
      assertEquals(1,Collections.frequency(outcomes,"ok"));assertEquals(1,Collections.frequency(outcomes,"duplicate_contact_phone"));
    }
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_member_invites WHERE contact='13900009503'",Integer.class));
  }
}
