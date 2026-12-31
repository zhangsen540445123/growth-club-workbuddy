package com.growthclub.auth;

import com.growthclub.common.*;
import com.growthclub.mapper.*;
import com.growthclub.security.*;
import com.growthclub.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class WechatPublicSessionTest {
  final IdentityMapper identities=mock(IdentityMapper.class);
  final JwtService jwt=mock(JwtService.class);
  final CurrentIdentityResolver resolver=mock(CurrentIdentityResolver.class);
  final WeChatClient wechat=mock(WeChatClient.class);
  final AuthService service=new AuthService(wechat,identities,mock(AdminMapper.class),jwt,mock(PasswordEncoder.class),mock(NotificationService.class),mock(JsonSupport.class),resolver,mock(MembershipService.class),mock(VerifiedPhoneService.class));
  @Test void statusOnlyReturnsFlagsAndNeverIssuesMembershipTokenOrLoadsProfile(){
    when(jwt.parse("pending")).thenReturn(new AuthPrincipal("open","wechat_pending","pending","User"));
    when(identities.findWechatIdentity("open")).thenReturn(Map.of("openid","open"));when(identities.countVerifiedPhone("open")).thenReturn(1);
    var state=service.wechatStatus("pending");assertEquals(true,state.get("phoneVerified"));assertEquals(false,state.get("memberVerified"));assertEquals("not_registered",state.get("memberReason"));
    assertFalse(state.containsKey("profile"));assertFalse(state.containsKey("token"));verify(jwt,never()).issue(any());verify(identities,never()).findProfileByUserId(anyString());
  }
  @Test void pendingStatusRejectsMemberTokensAndExpiredTokens(){when(jwt.parse("member")).thenReturn(new AuthPrincipal("m","member","member","M"));when(jwt.parse("expired")).thenThrow(new IllegalArgumentException());assertEquals(401,assertThrows(ApiException.class,()->service.wechatStatus("member")).getStatus());assertEquals(401,assertThrows(ApiException.class,()->service.wechatStatus("expired")).getStatus());}
  @Test void linkedStatusIsReadOnlyAndDoesNotRollMembershipYears(){
    when(jwt.parse("pending")).thenReturn(new AuthPrincipal("open","wechat_pending","pending","User"));
    when(identities.findWechatIdentity("open")).thenReturn(Map.of("userId","member"));when(identities.countActiveProfile("member")).thenReturn(1);
    when(identities.countVerifiedPhone("open")).thenReturn(1);
    var status=service.wechatStatus("pending");assertEquals(true,status.get("memberVerified"));assertEquals(true,status.get("phoneVerified"));
    verifyNoInteractions(resolver);verify(jwt,never()).issue(any());
  }
  @Test void restrictedMemberCanStillObtainWechatSessionWithoutMemberData(){
    when(wechat.exchangeCode("code")).thenReturn(new WeChatClient.Session("open",null));
    when(identities.findWechatIdentity("open")).thenReturn(Map.of("openid","open","userId","disabled"));
    when(jwt.issue(any())).thenReturn("pending-token");
    var result=service.wechatLogin("code",null,null);assertEquals(false,result.get("phoneVerified"));assertEquals(false,result.get("memberVerified"));assertEquals("membership_restricted",result.get("memberReason"));assertTrue(result.containsKey("pendingToken"));assertFalse(result.containsKey("profile"));
    verify(identities,never()).insertProfile(any(),any(),any(),any(),any(),any(),any(),any(),any(),any(),any());
  }

  @Test void historicalMemberLinkDoesNotCountAsPhoneAuthorizationInPendingStatus(){
    when(jwt.parse("pending")).thenReturn(new AuthPrincipal("open","wechat_pending","pending","User"));
    when(identities.findWechatIdentity("open")).thenReturn(Map.of("userId","disabled"));
    var status=service.wechatStatus("pending");
    assertEquals(false,status.get("phoneVerified"));assertEquals(false,status.get("memberVerified"));assertEquals("membership_restricted",status.get("memberReason"));
    assertFalse(status.containsKey("token"));assertFalse(status.containsKey("profile"));verify(jwt,never()).issue(any());
  }

  @Test void realPhoneAuthorizationIsRememberedWithoutRestoringRestrictedMembership(){
    when(wechat.exchangeCode("code")).thenReturn(new WeChatClient.Session("open",null));
    when(jwt.parse("pending")).thenReturn(new AuthPrincipal("open","wechat_pending","pending","User"));
    when(jwt.issue(any())).thenReturn("pending");
    when(identities.findWechatIdentity("open")).thenReturn(Map.of("userId","disabled"));
    when(identities.countVerifiedPhone("open")).thenReturn(1);
    for(var result:List.of(service.wechatLogin("code",null,null),service.wechatStatus("pending"))){
      assertEquals(true,result.get("phoneVerified"));assertEquals(false,result.get("memberVerified"));assertEquals("membership_restricted",result.get("memberReason"));assertFalse(result.containsKey("token"));assertFalse(result.containsKey("profile"));
    }
  }

  @Test void pendingStatusWithoutPhoneProofStaysUnverifiedEvenIfLinkedProfileIsActive(){
    when(jwt.parse("pending")).thenReturn(new AuthPrincipal("open","wechat_pending","pending","User"));
    when(identities.findWechatIdentity("open")).thenReturn(Map.of("userId","member"));
    when(identities.countActiveProfile("member")).thenReturn(1);
    var status=service.wechatStatus("pending");assertEquals(false,status.get("phoneVerified"));assertEquals(true,status.get("memberVerified"));
    verify(jwt,never()).issue(any());verify(identities,never()).findProfileByUserId(anyString());
  }

  @Test void existingActiveMembersRetainLoginWithoutRepeatedPhoneAuthorization(){
    when(wechat.exchangeCode("code")).thenReturn(new WeChatClient.Session("open",null));
    when(identities.findWechatIdentity("open")).thenReturn(Map.of("userId","member"));
    when(resolver.resolve(any())).thenReturn(new AuthPrincipal("member","member","member","M"));
    when(identities.findProfileByUserId("member")).thenReturn(Map.of("status","active","role","member","displayName","M"));
    when(identities.countActiveProfile("member")).thenReturn(1);when(jwt.issue(any())).thenReturn("member-token");
    when(identities.countVerifiedPhoneForUser("member")).thenReturn(1);
    var login=service.wechatLogin("code",null,null);
    assertEquals("member-token",login.get("token"));assertEquals(true,login.get("phoneVerified"));assertEquals(true,login.get("memberVerified"));assertFalse(login.containsKey("pendingToken"));
    verify(wechat,never()).getPhoneNumber(anyString());
  }
}
