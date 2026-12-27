package com.growthclub.service;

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
class PostAvatarIntegrationTest {
  static final String AUTHOR="post-avatar-author",VIEWER="post-avatar-viewer";
  static final String FIRST="shared/post-avatar-author/growth-club-workbuddy/first.png";
  static final String SECOND="shared/post-avatar-author/growth-club-workbuddy/second.png";
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry){
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_parity"))throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired JdbcTemplate jdbc;
  @Autowired MemberService service;
  @Autowired MemberMapper mapper;
  @BeforeEach void fixtures(){
    for(String uid:List.of(AUTHOR,VIEWER))jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status) VALUES(?,?,?,'member','active')",uid,uid,uid);
    jdbc.update("INSERT INTO gcw_files(owner_user_id,kind,original_name,content_type,size_bytes,storage_path,access_key,visibility) VALUES(?,'image','first.png','image/png',1,?,'post-avatar-first','public'),(?,'image','second.png','image/png',1,?,'post-avatar-second','public')",AUTHOR,FIRST,AUTHOR,SECOND);
    login(AUTHOR);
  }
  void login(String uid){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(uid,"member","member",uid),null,List.of()));}
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  long post(String uid){
    var row=Maps.map("userId",uid,"ownerName",uid,"tag","随手记","title","post-avatar-history","body","History remains unchanged","visibility","public","kind","post","imagePath",null,"courseId",null);
    mapper.insertPost(row);return ((Number)row.get("id")).longValue();
  }
  @SuppressWarnings("unchecked") void assertEveryReadUses(long id,String url){
    assertEquals(url,service.postById(id).get("ownerAvatarUrl"));
    for(var result:List.of(service.postsPage(1,100),service.searchPosts("post-avatar-history",100))){
      var items=(List<Map<String,Object>>)result.get("items");
      assertEquals(url,items.stream().filter(p->((Number)p.get("id")).longValue()==id).findFirst().orElseThrow().get("ownerAvatarUrl"));
    }
    var posts=(List<Map<String,Object>>)service.myState().get("posts");
    assertEquals(url,posts.stream().filter(p->((Number)p.get("id")).longValue()==id).findFirst().orElseThrow().get("ownerAvatarUrl"));
  }
  @Test void avatarChangesReachExistingPostsForAuthorAndOtherMembersAcrossReadEndpoints(){
    long id=post(AUTHOR);
    service.updateMyAvatar(FIRST);assertEveryReadUses(id,"/api/files/public/post-avatar-first");
    service.updateMyProfile("Updated author",SECOND,null);
    assertEveryReadUses(id,"/api/files/public/post-avatar-second");
    login(VIEWER);assertEveryReadUses(id,"/api/files/public/post-avatar-second");
    var result=service.postById(id);
    assertEquals(SECOND,result.get("ownerAvatar"));assertEquals("History remains unchanged",result.get("body"));
    assertFalse(result.containsKey("contact"));assertFalse(result.containsKey("archive"));
  }
  @Test void externalLegacyAvatarIsReadFromTheAuthorInsteadOfTheViewer(){
    long id=post(AUTHOR);
    jdbc.update("UPDATE gcw_profiles SET avatar_url='https://example.test/author.png' WHERE user_id=?",AUTHOR);
    jdbc.update("UPDATE gcw_profiles SET avatar_url='https://example.test/viewer.png' WHERE user_id=?",VIEWER);
    login(VIEWER);
    assertEquals("https://example.test/author.png",service.postById(id).get("ownerAvatarUrl"));
    assertNull(service.postById(id).get("ownerAvatar"));
  }
  @Test void linkedAdminPostsUseTheirMemberProfileAvatarAndUnlinkedAdminsHaveNoAvatar(){
    service.updateMyAvatar(FIRST);
    jdbc.update("INSERT INTO sys_admin_users(username,password_hash,display_name,role,status,linked_profile_user_id) VALUES('post-avatar-admin','disabled-fixture','Avatar admin','admin','disabled',?)",AUTHOR);
    long adminId=jdbc.queryForObject("SELECT id FROM sys_admin_users WHERE username='post-avatar-admin'",Long.class);
    long id=post("admin:"+adminId);
    assertEquals("/api/files/public/post-avatar-first",service.postById(id).get("ownerAvatarUrl"));
    jdbc.update("UPDATE sys_admin_users SET linked_profile_user_id=NULL WHERE id=?",adminId);
    var result=service.postById(id);assertNull(result.get("ownerAvatar"));assertNull(result.get("ownerAvatarUrl"));assertEquals("管理员",result.get("ownerTag"));
  }
  @Test void missingAvatarOrMissingAuthorKeepsThePostReadable(){
    long noAvatar=post(AUTHOR),noAuthor=post("post-avatar-missing");
    for(long id:List.of(noAvatar,noAuthor)){
      var result=service.postById(id);assertNull(result.get("ownerAvatar"));assertNull(result.get("ownerAvatarUrl"));assertNotNull(result.get("ownerTag"));
    }
    service.updateMyAvatar(FIRST);
    assertEquals("/api/files/public/post-avatar-first",service.postById(noAvatar).get("ownerAvatarUrl"));
    jdbc.update("UPDATE gcw_profiles SET avatar=NULL,avatar_url=NULL WHERE user_id=?",AUTHOR);
    assertNull(service.postById(noAvatar).get("ownerAvatarUrl"));
  }
}
