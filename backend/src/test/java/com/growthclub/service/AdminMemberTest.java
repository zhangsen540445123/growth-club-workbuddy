package com.growthclub.service;

import com.growthclub.common.ApiException;
import com.growthclub.mapper.*;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdminMemberTest {
  @BeforeEach void login() {
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("1","admin","admin","Admin"),null,List.of()));
  }
  @AfterEach void logout() { SecurityContextHolder.clearContext(); }

  @Test void ignoresBothLegacyDateFieldConventions() {
    for (boolean camel : List.of(true,false)) {
      var identity=mock(IdentityMapper.class);
      when(identity.findProfileByUserId("member")).thenReturn(Map.of("displayName","Member","status","active"));
      var jdbc=mock(JdbcTemplate.class);
      when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
      var service=new AdminService(mock(MemberMapper.class),identity,null,mock(MemberService.class),null,mock(AuditService.class),null,jdbc,null);
      service.saveMember(Map.of("user_id","member",camel?"validUntil":"valid_until","2028-01-01",camel?"validFrom":"valid_from","2026-01-01"));
      var args=ArgumentCaptor.forClass(Object[].class);
      verify(jdbc).update(anyString(),args.capture());
      assertEquals(com.growthclub.common.MembershipLabels.calendarYear(),args.getValue()[2]);
      assertEquals(com.growthclub.common.MembershipLabels.calendarYear(),args.getValue()[3]);
      assertFalse(Arrays.stream(args.getValue()).anyMatch(java.sql.Date.class::isInstance));
    }
  }

  @Test void restoringAnOwnRevokedMembershipUpdatesTheExistingProfileOnly() {
    var identity=mock(IdentityMapper.class);
    when(identity.findProfileByUserId("member")).thenReturn(Map.of("displayName","Member","status","expired","role","member","memberYear",2026,"joinedYear",2024,"rights","Original rights"));
    when(identity.lockProfileContacts()).thenReturn(List.of(Map.of("userId","member","contact","13900009460")));
    when(identity.lockInviteContacts()).thenReturn(List.of(Map.of("id",1L,"contact","13900009460","status","revoked","boundUserId","member")));
    var jdbc=mock(JdbcTemplate.class);when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
    var audit=mock(AuditService.class);
    var service=new AdminService(mock(MemberMapper.class),identity,null,mock(MemberService.class),null,audit,null,jdbc,null);
    var result=service.saveMember(Map.of("user_id","member","contact","+86 139-0000-9460","status","active"));
    assertEquals("member",result.get("user_id"));
    var sql=ArgumentCaptor.forClass(String.class);var args=ArgumentCaptor.forClass(Object[].class);
    verify(jdbc).update(sql.capture(),args.capture());
    assertTrue(sql.getValue().startsWith("UPDATE gcw_profiles SET"));
    assertFalse(sql.getValue().contains("role="));assertFalse(sql.getValue().contains("member_no="));
    assertArrayEquals(new Object[]{"Member","active",2026,2024,"",null,"Original rights","13900009460","member"},args.getValue());
    verify(identity,never()).insertInvite(anyMap());
    verify(audit).log(eq("1"),eq("Admin"),eq("save_member"),eq("gcw_profiles"),eq("member"),any());
  }

  @Test void restoringMembershipStillRejectsAnotherOwnersPhoneBeforeWriting() {
    var identity=mock(IdentityMapper.class);
    when(identity.lockProfileContacts()).thenReturn(List.of(Map.of("userId","other","contact","13900009460")));
    var jdbc=mock(JdbcTemplate.class);var audit=mock(AuditService.class);
    var service=new AdminService(mock(MemberMapper.class),identity,null,mock(MemberService.class),null,audit,null,jdbc,null);
    assertEquals("duplicate_contact_phone",assertThrows(ApiException.class,()->service.saveMember(Map.of("user_id","member","contact","13900009460","status","active"))).getErrorCode());
    verifyNoInteractions(jdbc,audit);
  }
}
