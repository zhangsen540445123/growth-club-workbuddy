package com.growthclub.service;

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

  @Test void acceptsBothDateFieldConventions() {
    for (boolean camel : List.of(true,false)) {
      var identity=mock(IdentityMapper.class);
      when(identity.findProfileByUserId("member")).thenReturn(Map.of("displayName","Member","status","active"));
      var jdbc=mock(JdbcTemplate.class);
      when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
      var service=new AdminService(mock(MemberMapper.class),identity,null,mock(MemberService.class),null,mock(AuditService.class),null,jdbc,null);
      service.saveMember(Map.of("user_id","member",camel?"validUntil":"valid_until","2028-01-01",camel?"validFrom":"valid_from","2026-01-01"));
      var args=ArgumentCaptor.forClass(Object[].class);
      verify(jdbc).update(anyString(),args.capture());
      assertEquals(java.sql.Date.valueOf("2026-01-01"),args.getValue()[2]);
      assertEquals(java.sql.Date.valueOf("2028-01-01"),args.getValue()[3]);
    }
  }
}
