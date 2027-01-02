package com.growthclub.service;

import com.growthclub.common.*;
import com.growthclub.mapper.*;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PendingInviteEditTest {
  final IdentityMapper identities=mock(IdentityMapper.class);
  final MemberService member=mock(MemberService.class);
  final AuditService audit=mock(AuditService.class);
  final AdminService service=new AdminService(mock(MemberMapper.class),identities,null,member,null,audit,null,null,null);
  @BeforeEach void setup(){
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("1","admin","admin","Admin"),null,List.of()));
    when(identities.lockIdentityChanges()).thenReturn(1);
    when(identities.lockInviteContacts()).thenReturn(List.of(Map.of("id",7L,"status","pending","contact","13900009501")));
    when(identities.lockProfileContacts()).thenReturn(List.of());
    when(identities.lockInviteById(7)).thenReturn(Map.of("id",7L,"displayName","Before","contact","13900009501","status","pending"));
    when(identities.updatePendingInvite(anyLong(),anyString(),anyString())).thenReturn(1);
  }
  @AfterEach void cleanup(){SecurityContextHolder.clearContext();}

  @Test void editsInPlaceWithNormalizedPhoneAndAudit(){
    var result=service.updateInvite(7,Map.of("display_name"," After ","contact","+86 139-0000-9502"));
    assertEquals("13900009502",result.get("contact"));assertEquals(7L,result.get("id"));
    var order=inOrder(member,identities,audit);
    order.verify(member).requirePermission("manage_invites");order.verify(identities).lockIdentityChanges();
    order.verify(identities).lockProfileContacts();order.verify(identities).lockInviteContacts();
    order.verify(identities).lockInviteById(7);order.verify(identities).updatePendingInvite(7,"After","13900009502");
    order.verify(audit).log(eq("1"),eq("Admin"),eq("update_invite"),eq("gcw_member_invites"),eq("7"),any());
    verify(identities,never()).insertInvite(anyMap());verify(identities,never()).deleteInvite(anyLong());
  }
  @Test void ownPhoneCanBeKeptAndOmittedNameIsPreserved(){
    service.updateInvite(7,Map.of("contact","8613900009501"));verify(identities).updatePendingInvite(7,"Before","13900009501");
  }
  @Test void rejectsNormalizedProfileCollision(){
    when(identities.lockProfileContacts()).thenReturn(List.of(Map.of("userId","other","contact","+86 139-0000-9502")));
    assertFailure("duplicate_contact_phone",Map.of("contact","13900009502"));
  }
  @ParameterizedTest @ValueSource(strings={"pending","bound","revoked"})
  void rejectsPhoneOfAnyOtherRosterIdentity(String status){
    when(identities.lockInviteContacts()).thenReturn(List.of(Map.of("id",8L,"status",status,"contact","13900009502")));
    assertFailure("duplicate_contact_phone",Map.of("contact","13900009502"));
  }
  @ParameterizedTest @ValueSource(strings={"bound","revoked"})
  void rejectsNonPendingState(String status){
    when(identities.lockInviteById(7)).thenReturn(Map.of("status",status));assertFailure("invite_not_pending",Map.of("contact","13900009502"));
  }
  @Test void evenPendingRowCannotHaveBoundIdentity(){
    when(identities.lockInviteById(7)).thenReturn(Map.of("status","pending","boundUserId","claimed"));assertFailure("invite_not_pending",Map.of("contact","13900009502"));
  }
  @Test void rejectsMissingInvite(){when(identities.lockInviteById(7)).thenReturn(null);assertFailure("not_found",Map.of("contact","13900009502"));}
  @Test void rejectsInvalidInputAndPrivilegeChanges(){
    for(var input:List.<Map<String,Object>>of(Map.of("contact","bad"),Map.of("display_name"," "),Map.of("display_name","a".repeat(65)),Map.of("contact","")))
      assertThrows(ApiException.class,()->service.updateInvite(7,input));
    for(String key:List.of("role","member_year","status","member_no","bound_user_id"))assertFailure("invalid_input",Map.of(key,"admin"));
    verify(identities,never()).updatePendingInvite(anyLong(),anyString(),anyString());verifyNoInteractions(audit);
  }
  @Test void deniesBeforeReadingContactsWithoutPermission(){
    doThrow(ApiException.forbidden("forbidden","Denied")).when(member).requirePermission("manage_invites");
    assertFailure("forbidden",Map.of("contact","13900009502"));verifyNoInteractions(identities);
  }
  @Test void conditionalUpdateMustSucceedBeforeAudit(){
    when(identities.updatePendingInvite(anyLong(),anyString(),anyString())).thenReturn(0);
    assertEquals("invite_not_pending",assertThrows(ApiException.class,()->service.updateInvite(7,Map.of("contact","13900009502"))).getErrorCode());verifyNoInteractions(audit);
  }
  void assertFailure(String code,Map<String,Object> input){
    assertEquals(code,assertThrows(ApiException.class,()->service.updateInvite(7,input)).getErrorCode());
    verify(identities,never()).updatePendingInvite(anyLong(),anyString(),anyString());verifyNoInteractions(audit);
  }
}
