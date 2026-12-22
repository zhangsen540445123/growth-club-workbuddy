package com.growthclub.service;

import com.growthclub.common.ApiException;
import com.growthclub.common.Maps;
import com.growthclub.mapper.MemberMapper;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class PostDiscoveryIntegrationTest {
  static final String USER="post-discovery-fixture",OTHER="post-discovery-other";
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry){
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Requires isolated local database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired MemberService service;
  @Autowired MemberMapper mapper;
  @BeforeEach void login(){
    for(String uid:List.of(USER,OTHER))jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status) VALUES(?,?,?,'member','active')",uid,uid,uid);
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(USER,"member","member","Fixture"),null,List.of()));
  }
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  long post(String uid,String title,String body,String visibility,boolean hidden){
    var row=Maps.map("userId",uid,"ownerName",uid,"tag","discovery-tag","title",title,"body",body,"visibility",visibility,"kind","post","imagePath",null,"courseId",null);
    mapper.insertPost(row);long id=((Number)row.get("id")).longValue();
    jdbc.update("UPDATE gcw_posts SET hidden=? WHERE id=?",hidden,id);return id;
  }
  @SuppressWarnings("unchecked") List<Map<String,Object>> search(String query,int limit){return (List<Map<String,Object>>)service.searchPosts(query,limit).get("items");}
  @Test void searchAndDeepLinkReachBeyondInitialThreeHundred(){
    long old=post(OTHER,"discovery-ancient","old body","public",false);
    jdbc.update("UPDATE gcw_posts SET created_at='2001-01-01' WHERE id=?",old);
    List<Object[]> batch=new ArrayList<>();
    for(int i=0;i<305;i++)batch.add(new Object[]{OTHER,OTHER,"recent "+i});
    jdbc.batchUpdate("INSERT INTO gcw_posts(user_id,owner_name,body) VALUES(?,?,?)",batch);
    assertFalse(mapper.listMemberPosts(USER,300,0).stream().anyMatch(p->((Number)p.get("id")).longValue()==old));
    assertEquals(old,((Number)search("discovery-ancient",50).getFirst().get("id")).longValue());
    assertEquals("old body",service.postById(old).get("body"));
  }
  @Test void searchAndLookupUseIdenticalPrivateAndHiddenRules(){
    long ownPrivate=post(USER,"discovery-private","body","private",true);
    long otherPrivate=post(OTHER,"discovery-private","body","private",false);
    long otherHidden=post(OTHER,"discovery-private","body","public",true);
    var items=search("discovery-private",100);assertEquals(1,items.size());assertEquals(ownPrivate,((Number)items.getFirst().get("id")).longValue());
    assertEquals(true,service.postById(ownPrivate).get("private"));
    assertThrows(ApiException.class,()->service.postById(otherPrivate));assertThrows(ApiException.class,()->service.postById(otherHidden));
  }
  @Test void searchCoversAuthorAndTagAndKeepsCompleteProjection(){
    long id=post(OTHER,"plain","plain body","public",false);
    mapper.insertComment(Maps.map("postId",id,"userId",USER,"authorName","Fixture","body","reply","toName",null));
    assertEquals(1,search("discovery-tag",50).size());
    var row=search(OTHER,50).getFirst();assertNotNull(row.get("ownerTag"));assertEquals(1,((List<?>)row.get("replies")).size());
  }
  @Test void queryIsLiteralAndBlankDoesNotDumpHistory(){
    post(OTHER,"discovery-100%_literal","text","public",false);post(OTHER,"discovery-other","text","public",false);
    assertEquals(1,search("100%_literal",50).size());assertTrue(search("' OR 1=1 --",50).isEmpty());assertTrue(search(" ",50).isEmpty());
    assertThrows(ApiException.class,()->search("a".repeat(201),50));
  }
  @Test void limitAndActiveMembershipAreEnforced(){
    for(int i=0;i<3;i++)post(OTHER,"discovery-limit","body","public",false);
    assertEquals(1,search("discovery-limit",0).size());
    jdbc.update("UPDATE gcw_profiles SET status='paused' WHERE user_id=?",USER);
    assertThrows(ApiException.class,()->search("discovery-limit",50));assertThrows(ApiException.class,()->service.postById(1));
  }
}
