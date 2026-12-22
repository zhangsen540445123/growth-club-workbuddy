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
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class MembershipModelIntegrationTest {
  static final String USER="membership-model-fixture";
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry){
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired IdentityMapper identity;
  @Autowired CurrentIdentityResolver resolver;
  @Autowired MemberService member;
  @Autowired AdminService admin;
  @Autowired MembershipService membership;
  @Autowired org.apache.ibatis.session.SqlSession sqlSession;
  @BeforeEach void fixtures(){
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status,joined_year,member_year,valid_from,valid_until) VALUES(?,'MEMBERSHIP-MODEL','Model fixture','member','active',2020,2024,'2090-01-01','2001-01-01')",USER);
    login("1","admin","admin");
  }
  void login(String id,String type,String role){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(id,type,role,"Fixture"),null,List.of()));}
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  @Test void activeMembershipIgnoresDatesAndRollsYearWithHistoryPreserved(){
    var principal=resolver.resolve(new AuthPrincipal(USER,"member","member","Fixture"));
    assertNotNull(principal);
    var row=identity.findProfileByUserId(USER);
    assertEquals(MembershipLabels.calendarYear(),row.get("memberYear"));assertEquals(2020,row.get("joinedYear"));
    assertEquals(java.sql.Date.valueOf("2001-01-01"),row.get("validUntil"));
    resolver.resolve(principal);
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs WHERE target_id=? AND action='roll_member_year'",Integer.class,USER));
    login(USER,"member","member");
    assertEquals("创始会员",member.identity().get("displayTag"));
    jdbc.update("UPDATE gcw_profiles SET status='expired' WHERE user_id=?",USER);
    sqlSession.clearCache();
    assertNull(resolver.resolve(principal));
  }
  @Test void editYearsAndTagWithoutChangingHistoricalDates(){
    admin.saveMember(Map.of("user_id",USER,"member_year",2025,"joined_year",2021,"valid_until","invalid-legacy-date"));
    var row=identity.findProfileByUserId(USER);
    assertEquals(2025,row.get("memberYear"));assertEquals(2021,row.get("joinedYear"));
    assertEquals(java.sql.Date.valueOf("2001-01-01"),row.get("validUntil"));
    assertThrows(ApiException.class,()->admin.saveMember(Map.of("user_id",USER,"member_year",2101)));
  }
  @Test void importedYearsSupportBatchAndRowOverrideAndIgnoreLegacyExpiry(){
    var result=admin.importMembers(List.of(Map.of("display_name","Batch","contact","13900009401","valid_until","bad-date"),Map.of("display_name","Override","contact","13900009402","member_year",2023)),2025);
    assertEquals(2,result.get("created"));
    assertEquals(2025,identity.findPendingInviteByContact("13900009401").get("memberYear"));
    assertEquals(2023,identity.findPendingInviteByContact("13900009402").get("memberYear"));
    assertNull(identity.findPendingInviteByContact("13900009401").get("validUntil"));
  }
  @Test void memberCannotSetTagWhileStaffTagKeepsPermissions(){
    login(USER,"member","member");assertThrows(ApiException.class,()->member.updateMyTag("团队"));
    jdbc.update("UPDATE gcw_profiles SET role='assistant' WHERE user_id=?",USER);
    login(USER,"member","assistant");member.updateMyTag("陪伴教练");
    assertEquals("陪伴教练",member.identity().get("displayTag"));
    assertEquals("assistant",identity.findProfileByUserId(USER).get("role"));
    member.updateMyTag(" ");assertEquals("助教",member.identity().get("displayTag"));
  }
  @Test void loginRollsAllActiveMembersAndLeavesDisabledYearsAndJoinedYears(){
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,status,joined_year,member_year) VALUES('membership-disabled','MEMBERSHIP-DISABLED','Disabled','expired',2021,2023)");
    membership.rollAll("1","Fixture");membership.rollAll("1","Fixture");
    assertEquals(MembershipLabels.calendarYear(),jdbc.queryForObject("SELECT member_year FROM gcw_profiles WHERE user_id=?",Integer.class,USER));
    assertEquals(2020,jdbc.queryForObject("SELECT joined_year FROM gcw_profiles WHERE user_id=?",Integer.class,USER));
    assertEquals(2023,jdbc.queryForObject("SELECT member_year FROM gcw_profiles WHERE user_id='membership-disabled'",Integer.class));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs WHERE action='roll_member_year' AND target_id=?",Integer.class,String.valueOf(MembershipLabels.calendarYear())));
  }
  @Test void bulkYearTouchesOnlySelectedActiveMembersAndKeepsJoinedYear(){
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,status,joined_year,member_year) VALUES('membership-paused','MEMBERSHIP-PAUSED','Paused','paused',2021,2023)");
    var result=admin.bulkMemberYear(2027,List.of(USER,USER,"membership-paused"));
    assertEquals(1,result.get("rows"));
    assertEquals(2027,jdbc.queryForObject("SELECT member_year FROM gcw_profiles WHERE user_id=?",Integer.class,USER));
    assertEquals(2020,jdbc.queryForObject("SELECT joined_year FROM gcw_profiles WHERE user_id=?",Integer.class,USER));
    assertEquals(2023,jdbc.queryForObject("SELECT member_year FROM gcw_profiles WHERE user_id='membership-paused'",Integer.class));
    assertThrows(ApiException.class,()->admin.bulkMemberYear(2101,List.of(USER)));
    assertThrows(ApiException.class,()->admin.bulkMemberYear(2027,List.of()));
  }
}
