package com.growthclub.service;

import com.growthclub.mapper.IdentityMapper;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.mockito.Mockito.*;

class StaffMembershipYearTest {
  @Test void staffMembershipYearsAreNeitherRequiredNorAutomaticallyChanged(){
    for(String role:List.of("admin","operator","assistant")){
      var mapper=mock(IdentityMapper.class);when(mapper.findProfileByUserId("staff")).thenReturn(Map.of("role",role,"status","active","memberYear",2020));
      var audit=mock(AuditService.class);new MembershipService(mapper,audit).rollYear("staff");verify(mapper,never()).rollMembershipYear(anyString(),anyInt());verifyNoInteractions(audit);
    }
  }
  @Test void ordinaryActiveMembersStillRollToCurrentCalendarYear(){
    var mapper=mock(IdentityMapper.class);when(mapper.findProfileByUserId("member")).thenReturn(Map.of("role","member","status","active","memberYear",2020));
    new MembershipService(mapper,mock(AuditService.class)).rollYear("member");verify(mapper).rollMembershipYear("member",com.growthclub.common.MembershipLabels.calendarYear());
  }
}
