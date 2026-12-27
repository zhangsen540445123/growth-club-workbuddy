package com.growthclub.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.*;
import com.growthclub.mapper.*;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MemberNotificationTest {
  MemberMapper mapper=mock(MemberMapper.class);
  IdentityMapper identity=mock(IdentityMapper.class);
  NotificationMapper notifications=mock(NotificationMapper.class);
  MemberService service=new MemberService(mapper,identity,mock(GrowthService.class),notifications,null,null,new JsonSupport(new ObjectMapper()));
  @BeforeEach void login() {
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("actor","member","member","Actor"),null,List.of()));
    when(mapper.countActiveProfile("actor")).thenReturn(1);
    when(mapper.countVisiblePost(1L,"actor",0)).thenReturn(1);
    when(mapper.findPostOwner(1L)).thenReturn("author");
    when(identity.findDisplayName("actor")).thenReturn("Actor");
  }
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  @Test void positiveInteractionsNotifyAuthorButUndoDoesNot() {
    service.addComment(1L,"Hello",null);
    service.toggleLike(1L);
    service.toggleBookmark(1L);
    verify(notifications).insert(eq("author"),anyString(),eq("Actor：Hello"),eq("comment"),eq("post"),eq("1"));
    verify(notifications).insert(eq("author"),anyString(),anyString(),eq("like"),eq("post"),eq("1"));
    verify(notifications).insert(eq("author"),anyString(),anyString(),eq("bookmark"),eq("post"),eq("1"));
    when(mapper.countLike(1L,"actor")).thenReturn(1);
    when(mapper.countBookmark(1L,"actor")).thenReturn(1);
    service.toggleLike(1L); service.toggleBookmark(1L);
    verifyNoMoreInteractions(notifications);
  }
  @Test void selfInteractionsDoNotNotify() {
    when(mapper.findPostOwner(1L)).thenReturn("actor");
    service.addComment(1L,"Hello",null); service.toggleLike(1L); service.toggleBookmark(1L);
    verifyNoInteractions(notifications);
  }
  @Test void questionStatusNotifiesOwnerAndMissingQuestionFails() {
    var sender=mock(NotificationService.class);
    var admin=new AdminService(mapper,identity,null,mock(MemberService.class),sender,mock(AuditService.class),null,null,null);
    when(mapper.findQuestion(7L)).thenReturn(null);
    assertThrows(ApiException.class,()->admin.setQuestionStatus(7L,"已入选"));
    when(mapper.findQuestion(7L)).thenReturn(Map.of("userId","author","body","Question"));
    assertEquals(true,admin.setQuestionStatus(7L,"已入选").get("notified"));
    verify(sender).send(eq("author"),anyString(),eq("状态已更新为：已入选，点击查看详情。"),eq("question_status"),eq("question"),eq("7"));
  }
}
