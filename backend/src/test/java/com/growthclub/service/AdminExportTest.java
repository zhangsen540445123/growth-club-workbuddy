package com.growthclub.service;

import com.growthclub.mapper.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminExportTest {
  @Test void inviteExportKeepsColumnsRolesAndEscapesText() {
    var identity=mock(IdentityMapper.class);
    var member=mock(MemberService.class);
    when(identity.listInvites(null)).thenReturn(List.of(Map.of(
      "code","GCW-TEST", "memberNo","GCW-2026-1", "displayName","测试,\"成员\"",
      "role","assistant", "contact","13800000000", "status","pending", "validUntil","2027-12-31")));
    var admin=new AdminService(null,identity,null,member,null,null,null,null,null);
    var result=admin.exportCsv("invites");
    assertEquals(1,result.get("rows"));
    assertTrue(result.get("csv").toString().contains("\"测试,\"\"成员\"\"\",\"助教\""));
    assertTrue(result.get("csv").toString().startsWith("\ufeff邀请码,会员编号,姓名,角色,联系方式,状态,有效期至\n"));
    verify(member).requirePermission("export_csv");
  }
}
