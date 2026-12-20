package com.growthclub.service;

import com.growthclub.common.JsonSupport;
import com.growthclub.mapper.GrowthMapper;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GrowthServiceTest {
  @Test void duplicateEventReturnsZeroAwardedPoints() {
    GrowthMapper mapper=mock(GrowthMapper.class);
    when(mapper.countReplyEvent("u1",2L)).thenReturn(1);
    when(mapper.findRule("reply")).thenReturn(Map.of("enabled",1,"points",2,"dailyCap",3));
    when(mapper.insertLedger("u1","reply","2",2)).thenReturn(0);
    var result=new GrowthService(mapper,new JsonSupport(new com.fasterxml.jackson.databind.ObjectMapper())).award("u1","reply","2");
    assertEquals(0,result.get("points"));
    assertEquals(false,result.get("fresh"));
    verify(mapper,never()).insertActivity(anyString(),anyString(),anyString());
  }
  @Test void awardsConfiguredPointsAndVerifiesRealCourseEvent() {
    GrowthMapper mapper=mock(GrowthMapper.class); JsonSupport json=new JsonSupport(new com.fasterxml.jackson.databind.ObjectMapper());
    GrowthService service=new GrowthService(mapper,json);
    when(mapper.countCourse("u1",1L)).thenReturn(1);
    when(mapper.findRule("course")).thenReturn(Map.of("enabled",1,"points",5,"dailyCap",0));
    when(mapper.insertLedger("u1","course","1",5)).thenReturn(1);
    when(mapper.listBadges()).thenReturn(List.of());
    Map<String,Object> r=service.award("u1","course","1");
    assertEquals(5,r.get("points")); assertEquals(true,r.get("fresh")); verify(mapper).insertActivity("u1","course","1");
  }
  @Test void skipsPointsAtDailyCapAndIgnoresFakeEvents() {
    GrowthMapper mapper=mock(GrowthMapper.class); GrowthService service=new GrowthService(mapper,new JsonSupport(new com.fasterxml.jackson.databind.ObjectMapper()));
    when(mapper.countPost("u1",2L,"goodnews")).thenReturn(1); when(mapper.findRule("good")).thenReturn(Map.of("enabled",1,"points",5,"dailyCap",1));
    when(mapper.countTodayPositive("u1","good")).thenReturn(1); when(mapper.insertLedger("u1","good","2",0)).thenReturn(1); when(mapper.listBadges()).thenReturn(List.of());
    Map<String,Object> r=service.award("u1","good","2"); assertEquals(0,r.get("points"));
    assertEquals("daily_cap",r.get("reason"));
    assertEquals(false,r.get("fresh"));
    verify(mapper,never()).insertLedger(anyString(),anyString(),anyString(),anyInt());
    verify(mapper,never()).insertActivity(anyString(),anyString(),anyString());
    verify(mapper,never()).listBadges();
    GrowthMapper m2=mock(GrowthMapper.class); when(m2.countPost("u1",9L,"assignment")).thenReturn(0); GrowthService s2=new GrowthService(m2,new JsonSupport(new com.fasterxml.jackson.databind.ObjectMapper()));
    Map<String,Object> fake=s2.award("u1","work","9"); assertEquals("event_not_found",fake.get("reason")); verify(m2,never()).insertLedger(anyString(),anyString(),anyString(),anyInt());
  }
  @Test void awardsHiddenBadgesToBoxesAndRegularBadgesDirectly() {
    GrowthMapper mapper=mock(GrowthMapper.class); GrowthService service=new GrowthService(mapper,new JsonSupport(new com.fasterxml.jackson.databind.ObjectMapper()));
    when(mapper.countCourse("u1",1L)).thenReturn(1); when(mapper.findRule("course")).thenReturn(Map.of("enabled",1,"points",5,"dailyCap",0)); when(mapper.insertLedger("u1","course","1",5)).thenReturn(1);
    when(mapper.listBadges()).thenReturn(List.of(Map.of("key","learn","name","学有所获","hidden",0,"conditionKind","course_count","conditionValue",1,"enabled",1),Map.of("key","warm","name","微光使者","hidden",1,"conditionKind","reply_distinct","conditionValue",1,"enabled",1)));
    when(mapper.countLedgerKind("u1","course")).thenReturn(1); when(mapper.countDistinctReplies("u1")).thenReturn(1);
    Map<String,Object> r=service.award("u1","course","1");
    assertTrue(((List<?>)r.get("badges")).contains("learn")); assertTrue(((List<?>)r.get("boxes")).contains("warm")); verify(mapper).insertUserBadge("u1","learn"); verify(mapper).insertBadgeBox("u1","warm");
  }
}
