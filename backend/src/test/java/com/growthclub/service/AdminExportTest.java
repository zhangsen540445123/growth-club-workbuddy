package com.growthclub.service;

import com.growthclub.mapper.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import com.growthclub.security.AuthPrincipal;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminExportTest {
  @BeforeEach void login(){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("1","admin","admin","Export"),null,List.of()));}
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  @Test void inviteExportKeepsColumnsRolesAndEscapesText() {
    var identity=mock(IdentityMapper.class);
    var member=mock(MemberService.class);
    when(identity.listInvites(null)).thenReturn(List.of(Map.of(
      "code","GCW-TEST", "memberNo","GCW-2026-1", "displayName","测试,\"成员\"",
      "role","assistant", "contact","13800000000", "status","pending", "validUntil","2027-12-31")));
    var admin=new AdminService(null,identity,null,member,null,mock(AuditService.class),null,null,null);
    var result=admin.exportCsv("invites");
    assertEquals(1,result.get("rows"));
    assertTrue(result.get("csv").toString().contains("\"测试,\"\"成员\"\"\",\"助教\""));
    assertTrue(result.get("csv").toString().startsWith("\ufeff会员编号,姓名,角色,年度,手机号\n"));
    assertFalse(result.get("csv").toString().contains("GCW-TEST"));
    verify(member).requirePermission("export_csv");
  }
  @Test void historicalYearExportUsesJoinedYearAndCountsMultilineNamesAsOneRow(){
    var identity=mock(IdentityMapper.class);var audit=mock(AuditService.class);
    int cy=com.growthclub.common.MembershipLabels.calendarYear();
    when(identity.listProfiles()).thenReturn(List.of(
      Map.of("memberNo","OLD","displayName","Line1\nLine2","role","member","memberYear",cy,"joinedYear",2020),
      Map.of("memberNo","NEW","displayName","New","role","member","memberYear",cy,"joinedYear",cy)));
    var admin=new AdminService(null,identity,null,mock(MemberService.class),null,audit,null,null,null);
    var result=admin.exportCsv("members",2024);
    assertEquals(1,result.get("rows"));assertTrue(result.get("filename").toString().contains("-2024-"));
    assertTrue(result.get("csv").toString().contains("创始会员"));assertFalse(result.get("csv").toString().contains("\"NEW\""));
    verify(audit).log(anyString(),anyString(),eq("export_csv"),anyString(),eq("members"),any());
  }
}
