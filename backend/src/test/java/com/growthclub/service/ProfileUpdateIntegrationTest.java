package com.growthclub.service;

import com.growthclub.common.ApiException;
import com.growthclub.mapper.IdentityMapper;
import com.growthclub.member.MemberController;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class ProfileUpdateIntegrationTest {
  static final String USER="profile-save-fixture",OTHER="profile-save-other";
  static final String IMAGE="shared/profile-save-fixture/growth-club-workbuddy/avatar.png";
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry){
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired MemberService member;
  @Autowired MemberExperienceService experience;
  @Autowired IdentityMapper identity;
  @Autowired MemberController controller;
  @BeforeEach void fixtures(){
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,avatar_url,role,status) VALUES(?,?,?,'https://example.test/old.png','member','active')",USER,USER,"Before");
    jdbc.update("INSERT INTO gcw_files(owner_user_id,kind,original_name,content_type,size_bytes,storage_path,access_key,visibility) VALUES(?,'image','avatar.png','image/png',1,?,'profile-save-image','public')",USER,IMAGE);
    login("member");
  }
  void login(String role){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(USER,"member",role,"Before"),null,List.of()));}
  @AfterEach void cleanup(){
    jdbc.update("DELETE FROM gcw_audit_logs WHERE actor_id=?",USER);
    jdbc.update("DELETE FROM gcw_user_prefs WHERE user_id=?",USER);
    jdbc.update("DELETE FROM gcw_files WHERE owner_user_id=?",USER);
    jdbc.update("DELETE FROM gcw_profiles WHERE user_id=?",USER);
    SecurityContextHolder.clearContext();
  }
  @Test void controllerSavesAvatarNameAndPreferenceAndSynchronizesHistory(){
    jdbc.update("INSERT INTO gcw_posts(user_id,owner_name,body) VALUES(?,'Before','Profile history')",USER);
    controller.profile(new MemberController.ProfileRequest(" After ",IMAGE,null,true));
    var profile=identity.findProfileByUserId(USER);
    assertEquals("After",profile.get("displayName"));assertEquals(IMAGE,profile.get("avatar"));
    assertNull(profile.get("avatarUrl"));
    assertEquals("After",jdbc.queryForObject("SELECT owner_name FROM gcw_posts WHERE user_id=?",String.class,USER));
    assertTrue((Boolean)experience.feedBadge().get("hide"));
  }
  @Test void oldNameOnlyRequestLeavesAvatarTagAndPreferenceUnchanged(){
    jdbc.update("UPDATE gcw_profiles SET role='operator',custom_tag='Existing tag' WHERE user_id=?",USER);login("operator");
    experience.setFeedBadge(true);
    controller.profile(new MemberController.ProfileRequest("Name only",null,null,null));
    var profile=identity.findProfileByUserId(USER);
    assertEquals("Name only",profile.get("displayName"));assertEquals("https://example.test/old.png",profile.get("avatarUrl"));
    assertEquals("Existing tag",profile.get("customTag"));assertTrue((Boolean)experience.feedBadge().get("hide"));
  }
  @Test void existingStaffRolesCanSaveAndClearOwnTagWithTheProfile(){
    for(String role:List.of("admin","operator","assistant")){
      jdbc.update("UPDATE gcw_profiles SET role=? WHERE user_id=?",role,USER);login(role);
      var result=experience.updateProfile("Staff",null,"Own tag",false);
      assertEquals("Own tag",result.get("customTag"));assertEquals(true,member.identity().get("canSetTag"));
      experience.updateProfile("Staff",null," ",null);
      assertNull(identity.findProfileByUserId(USER).get("customTag"));
    }
  }
  @Test void memberCannotSetTagThroughUnifiedOrExistingEndpoint(){
    assertThrows(ApiException.class,()->experience.updateProfile("Changed",IMAGE,"Forbidden tag",true));
    assertThrows(ApiException.class,()->member.updateMyTag("Forbidden tag"));
    assertEquals("Before",identity.findProfileByUserId(USER).get("displayName"));
    assertEquals("https://example.test/old.png",identity.findProfileByUserId(USER).get("avatarUrl"));
    assertEquals(false,member.identity().get("canSetTag"));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_user_prefs WHERE user_id=?",Integer.class,USER));
  }
  @Test void invalidAvatarOrNicknameCannotPartlyUpdateTheProfile(){
    for(String kind:List.of("missing","foreign","video")){
      if(!"missing".equals(kind))jdbc.update("UPDATE gcw_files SET owner_user_id=?,kind=? WHERE storage_path=?","foreign".equals(kind)?OTHER:USER,"video".equals(kind)?"video":"image",IMAGE);
      String path="missing".equals(kind)?"missing-path":IMAGE;
      assertThrows(ApiException.class,()->experience.updateProfile("Changed",path,null,true));
      assertEquals("Before",identity.findProfileByUserId(USER).get("displayName"));
    }
    jdbc.update("UPDATE gcw_files SET owner_user_id=?,kind='image' WHERE storage_path=?",USER,IMAGE);
    assertThrows(ApiException.class,()->experience.updateProfile(" ",IMAGE,null,true));
    assertThrows(ApiException.class,()->experience.updateProfile("a".repeat(31),IMAGE,null,true));
    assertNull(identity.findProfileByUserId(USER).get("avatar"));
  }
  @Test void invalidStaffTagPreventsAllChanges(){
    jdbc.update("UPDATE gcw_profiles SET role='assistant' WHERE user_id=?",USER);login("assistant");
    assertThrows(ApiException.class,()->experience.updateProfile("Changed",IMAGE,"a".repeat(25),true));
    assertEquals("Before",identity.findProfileByUserId(USER).get("displayName"));
    assertNull(identity.findProfileByUserId(USER).get("avatar"));
  }
  @Test @Transactional(propagation=Propagation.NOT_SUPPORTED) void preferenceDatabaseFailureRollsBackNameAndAvatar(){
    if(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS WHERE CONSTRAINT_SCHEMA=DATABASE() AND TABLE_NAME='gcw_user_prefs' AND CONSTRAINT_NAME='gcw_profile_save_failure_fixture'",Integer.class)>0)
      jdbc.execute("ALTER TABLE gcw_user_prefs DROP CHECK gcw_profile_save_failure_fixture");
    jdbc.execute("ALTER TABLE gcw_user_prefs ADD CONSTRAINT gcw_profile_save_failure_fixture CHECK (user_id<>'profile-save-fixture')");
    try{
      assertThrows(RuntimeException.class,()->experience.updateProfile("Should roll back",IMAGE,null,true));
      var profile=identity.findProfileByUserId(USER);
      assertEquals("Before",profile.get("displayName"));assertNull(profile.get("avatar"));
      assertEquals("https://example.test/old.png",profile.get("avatarUrl"));
      assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_user_prefs WHERE user_id=?",Integer.class,USER));
    }finally{jdbc.execute("ALTER TABLE gcw_user_prefs DROP CHECK gcw_profile_save_failure_fixture");}
  }
}
