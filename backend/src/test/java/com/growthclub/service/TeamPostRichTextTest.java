package com.growthclub.service;

import com.growthclub.common.*;
import com.growthclub.mapper.*;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TeamPostRichTextTest {
  final MemberMapper mapper=mock(MemberMapper.class);final MemberService member=mock(MemberService.class);
  final JdbcTemplate jdbc=mock(JdbcTemplate.class);final FileMapper files=mock(FileMapper.class);
  final AdminService service=new AdminService(mapper,mock(IdentityMapper.class),mock(AdminMapper.class),member,null,mock(AuditService.class),null,jdbc,null);
  static final String KEY="b".repeat(32),IMAGE="<img src=\"/api/files/public/"+KEY+"\">";
  @BeforeEach void login(){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("1","admin","admin","Admin"),null,List.of()));ReflectionTestUtils.setField(service,"postFiles",files);}
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  void post(String kind,String html){when(mapper.lockPost(9)).thenReturn(Maps.map("id",9,"kind",kind,"title","Title","body","Old text","bodyHtml",html,"visibility","public","tag","强哥思考笔记"));when(jdbc.queryForObject(anyString(),eq(Long.class),eq(9L))).thenReturn(0L);}
  @Test void publishingStoresSanitizedHtmlAndDerivedSearchableText()throws Exception{
    var con=mock(java.sql.Connection.class);var statement=mock(java.sql.PreparedStatement.class);when(con.prepareStatement(anyString(),anyInt())).thenReturn(statement);
    when(jdbc.update(any(PreparedStatementCreator.class),any(KeyHolder.class))).thenAnswer(call->{call.getArgument(0,PreparedStatementCreator.class).createPreparedStatement(con);call.getArgument(1,KeyHolder.class).getKeyList().add(Map.of("id",9L));return 1;});
    assertEquals(9L,service.teamPost("Title","untrusted fallback","<h1>Heading</h1><p><strong>Important</strong></p>",false).get("id"));
    verify(statement).setString(3,"Heading\nImportant");verify(statement).setString(4,"<h1>Heading</h1><p><strong>Important</strong></p>");verify(member).requirePermission("publish_team_post");
  }
  @Test void onlyOwnerUploadsOrExistingImagesAreAcceptedWhenEditing(){
    post("official",null);when(files.findByAccessKey(KEY)).thenReturn(Map.of("ownerUserId","other","kind","image","visibility","public"));
    assertThrows(ApiException.class,()->service.setPost(9,Map.of("bodyHtml",IMAGE)));verify(jdbc,never()).update(startsWith("UPDATE gcw_posts"),any(Object[].class));
    post("official",IMAGE);assertDoesNotThrow(()->service.setPost(9,Map.of("bodyHtml","<p>Kept</p>"+IMAGE)));
  }
  @Test void editingDerivesPlainTextAndModerationPreservesRichBody(){
    post("official","<p><strong>Old</strong></p>");service.setPost(9,Map.of("pinned",true));
    var values=ArgumentCaptor.forClass(Object[].class);verify(jdbc).update(startsWith("UPDATE gcw_posts"),values.capture());assertEquals("<p><strong>Old</strong></p>",values.getValue()[7]);
    clearInvocations(jdbc);service.setPost(9,Map.of("bodyHtml","<h2>New</h2><p>Text</p>","body","Wrong fallback"));
    verify(jdbc).update(startsWith("UPDATE gcw_posts"),values.capture());assertEquals("New\nText",values.getValue()[5]);
  }
  @Test void ordinaryPostsCannotInjectHtmlAndEmptyNotesAreRejected(){
    post("post",null);assertThrows(ApiException.class,()->service.setPost(9,Map.of("bodyHtml","<p>Not allowed</p>")));
    assertThrows(ApiException.class,()->service.teamPost("Title","","<p><br></p>",false));
  }
}
