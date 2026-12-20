package com.growthclub.service;

import com.growthclub.mapper.MemberMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisplayNameSyncTest {
  @Test void sharedRenameSynchronizesEveryOriginalProjection() {
    var mapper=mock(MemberMapper.class);
    var service=new MemberService(mapper,null,null,null,null,null,null);
    when(mapper.syncInviteDisplayNames("u","New")).thenReturn(1);
    when(mapper.syncAuditDisplayNames("u","New")).thenReturn(2);
    assertEquals(3,service.syncDisplayNames("u","New"));
    verify(mapper).syncPostDisplayNames("u","New");
    verify(mapper).syncCommentDisplayNames("u","New");
    verify(mapper).syncQuestionDisplayNames("u","New");
    verify(mapper).syncAnswerDisplayNames("u","New");
    verify(mapper).syncInviteDisplayNames("u","New");
    verify(mapper).syncAuditDisplayNames("u","New");
  }
}
