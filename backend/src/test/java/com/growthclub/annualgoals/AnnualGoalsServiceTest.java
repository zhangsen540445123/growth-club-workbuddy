package com.growthclub.annualgoals;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.JsonSupport;
import com.growthclub.mapper.IdentityMapper;
import com.growthclub.service.MemberService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AnnualGoalsServiceTest {
  final ObjectMapper json=new ObjectMapper();
  final MemberService member=mock(MemberService.class);
  final IdentityMapper profiles=mock(IdentityMapper.class);
  final TimeManagerClient client=mock(TimeManagerClient.class);

  @Test void localWinsPerCellAndRemoteOnlyFillsBlanks() throws Exception {
    int year=AnnualGoalArchives.currentYear();
    when(member.currentUserId()).thenReturn("alice");
    when(profiles.findProfileByUserId("alice")).thenReturn(Map.of("contact","+86 138-0000-0000","archive",json.writeValueAsString(Map.of("goalsByYear",Map.of(String.valueOf(year),List.of("Local text","   "))))));
    var remote=json.readTree("{\"study\":[{\"id\":\"1\",\"title\":\"Remote text\"}],\"experience\":[{\"id\":\"2\",\"title\":\"First\"}],\"core\":[{\"id\":\"3\",\"title\":\"Core word\"}]}");
    when(client.query("13800000000",year)).thenReturn(new TimeManagerClient.Result("ok",remote));
    var result=new AnnualGoalsService(member,profiles,new JsonSupport(json),client).get();
    var cells=(List<Map<String,Object>>)result.get("cells");
    assertEquals(9,cells.size());assertEquals("local",cells.get(0).get("source"));assertEquals(List.of(),cells.get(0).get("goals"));
    assertEquals("time_manager",cells.get(1).get("source"));assertEquals("生命状态",cells.get(4).get("label"));
    verify(profiles,never()).updateArchiveGoals(anyString(),anyString());verify(member).requireActiveMember();
  }
  @Test void missingPhoneAndUpstreamFailureKeepLocalData() {
    when(member.currentUserId()).thenReturn("alice");when(profiles.findProfileByUserId("alice")).thenReturn(Map.of("contact",""));
    assertEquals("no_phone",new AnnualGoalsService(member,profiles,new JsonSupport(json),client).get().get("remoteStatus"));
    verifyNoInteractions(client);
    when(profiles.findProfileByUserId("alice")).thenReturn(Map.of("contact","13800000000"));
    when(client.query("13800000000",AnnualGoalArchives.currentYear())).thenReturn(new TimeManagerClient.Result("auth_failed",null));
    assertEquals("auth_failed",new AnnualGoalsService(member,profiles,new JsonSupport(json),client).get().get("remoteStatus"));
  }
  @Test void previousYearAndLegacyDoNotLeakIntoCurrentYear() {
    int year=AnnualGoalArchives.currentYear();
    var result=AnnualGoalArchives.local(Map.of("goals",List.of("Legacy"),"goalsByYear",Map.of(String.valueOf(year-1),List.of("Previous"))),year,new JsonSupport(json));
    assertEquals(9,result.size());assertTrue(result.stream().allMatch(String::isEmpty));
  }
  @Test void orderingMatchesIncompleteFrogManualOrderAndCompletedLast() throws Exception {
    var goals=new java.util.ArrayList<com.fasterxml.jackson.databind.JsonNode>();
    for(String value:List.of("{\"id\":\"1\",\"completed\":true}","{\"id\":\"2\",\"sortOrder\":2}","{\"id\":\"3\",\"sortOrder\":1}","{\"id\":\"4\",\"isFrogGoal\":true}"))goals.add(json.readTree(value));
    goals.sort(AnnualGoalsService::compareGoals);
    assertEquals(List.of("4","3","2","1"),goals.stream().map(g->g.path("id").asText()).toList());
  }
  @Test void mixedManualAndMissingOrdersAreTransitive() throws Exception {
    var a=json.readTree("{\"sortOrder\":1,\"createdAt\":\"2026-01-01\"}");
    var b=json.readTree("{\"sortOrder\":2,\"createdAt\":\"2026-03-01\"}");
    var c=json.readTree("{\"createdAt\":\"2026-02-01\"}");
    assertTrue(AnnualGoalsService.compareGoals(a,b)<0);assertTrue(AnnualGoalsService.compareGoals(b,c)<0);assertTrue(AnnualGoalsService.compareGoals(a,c)<0);
  }
}
