package com.growthclub.service;

import com.growthclub.mapper.MemberMapper;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.mockito.Mockito.*;

class CourseViewEventTest {
  @AfterEach void logout() { SecurityContextHolder.clearContext(); }

  @Test void completionAndProgressDoNotAddOpeningEvents() {
    var mapper=mock(MemberMapper.class);
    var service=new MemberService(mapper,null,null,null,null,null,null);
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
        new AuthPrincipal("learner","member","member","Learner"),null,List.of()));
    when(mapper.countActiveProfile("learner")).thenReturn(1);
    when(mapper.findCourse(1)).thenReturn(Map.of("published",true));
    when(mapper.findCourseView(1,"learner")).thenReturn(Map.of("lastPosition",0));
    service.viewCourse(1);
    service.courseProgress(1,10,false);
    service.courseProgress(1,20,true);
    verify(mapper,times(1)).insertCourseViewEvent(1,"learner");
    verify(mapper,times(1)).upsertCourseView(1,"learner");
    verify(mapper).updateCourseProgress(1,"learner",10,0);
    verify(mapper).updateCourseProgress(1,"learner",20,1);
  }
}
