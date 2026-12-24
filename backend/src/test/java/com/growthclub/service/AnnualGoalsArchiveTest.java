package com.growthclub.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.annualgoals.AnnualGoalArchives;
import com.growthclub.common.ApiException;
import com.growthclub.common.JsonSupport;
import com.growthclub.mapper.MemberMapper;
import com.growthclub.security.AuthPrincipal;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AnnualGoalsArchiveTest {
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  @Test void saveTargetsCurrentYearAndRejectsCrossYearWithoutReward() {
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("alice","member","member","Alice"),null,List.of()));
    var mapper=mock(MemberMapper.class);when(mapper.countActiveProfile("alice")).thenReturn(1);
    var growth=mock(GrowthService.class);when(growth.award("alice","goals","archive")).thenReturn(Map.of());
    var service=new MemberService(mapper,null,growth,null,null,null,new JsonSupport(new ObjectMapper()));
    var local=Collections.nCopies(9,"");int year=AnnualGoalArchives.currentYear();
    var failure=assertThrows(ApiException.class,()->service.saveArchive("goals",local,year-1));
    assertEquals(409,failure.getStatus());verifyNoInteractions(growth);
    assertThrows(ApiException.class,()->service.saveArchive("goals",List.of("too short"),year));
    service.saveArchive("goals",local,year);
    verify(mapper).setAnnualGoals(eq("alice"),eq(year),anyString());verify(mapper,never()).setArchive(anyString(),anyString(),anyString());
    verify(growth).award("alice","goals","archive");
  }
}
