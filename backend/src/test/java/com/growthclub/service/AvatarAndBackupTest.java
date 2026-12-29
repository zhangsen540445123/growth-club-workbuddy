package com.growthclub.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.auth.WeChatClient;
import com.growthclub.common.*;
import com.growthclub.mapper.*;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AvatarAndBackupTest {
  final JsonSupport json=new JsonSupport(new ObjectMapper());
  @BeforeEach void login() {
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("alice","member","member","Alice"),null,List.of()));
  }
  @AfterEach void logout() {SecurityContextHolder.clearContext();}

  @Test void avatarRequiresOwnedImageAndReturnsStableUrl() {
    MemberMapper mapper=mock(MemberMapper.class); IdentityMapper identity=mock(IdentityMapper.class); FileMapper files=mock(FileMapper.class);
    when(mapper.countActiveProfile("alice")).thenReturn(1);
    var service=new MemberService(mapper,identity,mock(GrowthService.class),mock(NotificationMapper.class),files,mock(WeChatClient.class),json);
    String path="shared/alice/growth-club-workbuddy/example.png";
    assertThrows(ApiException.class,()->service.updateMyAvatar(path));
    when(files.findByPath(path)).thenReturn(Map.of("ownerUserId","bob","kind","image"));
    assertThrows(ApiException.class,()->service.updateMyAvatar(path));
    when(files.findByPath(path)).thenReturn(Map.of("ownerUserId","alice","kind","video"));
    assertThrows(ApiException.class,()->service.updateMyAvatar(path));
    verify(identity,never()).updateAvatar(anyString(),anyString());
    when(files.findByPath(path)).thenReturn(Map.of("ownerUserId","alice","kind","image","accessKey","stable"));
    assertEquals("/api/files/public/stable",service.updateMyAvatar(path).get("avatarUrl"));
    verify(identity).updateAvatar("alice",path);
  }

  AdminService admin(JdbcTemplate jdbc) {
    when(jdbc.queryForObject(anyString(),eq(Long.class))).thenReturn(0L);
    when(jdbc.queryForObject(eq("SELECT COUNT(*) FROM gcw_qa_control WHERE id=1"),eq(Long.class))).thenReturn(1L);
    return new AdminService(mock(MemberMapper.class),mock(IdentityMapper.class),mock(AdminMapper.class),mock(MemberService.class),mock(NotificationService.class),mock(AuditService.class),json,jdbc,null);
  }

  @Test void oldBackupRetainsFileMetadata() {
    JdbcTemplate jdbc=mock(JdbcTemplate.class);
    admin(jdbc).restoreBackup(Map.of("schemaVersion","2.0","tables",Map.of("gcw_profiles",List.of())));
    verify(jdbc,never()).update("DELETE FROM gcw_files");
    verify(jdbc,never()).update("DELETE FROM gcw_file_blobs");
    verify(jdbc,never()).update("DELETE FROM gcw_user_prefs");
  }

  @Test void oldBackupCannotOrphanExistingPublicImages(){
    JdbcTemplate jdbc=mock(JdbcTemplate.class);var service=admin(jdbc);
    when(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_public_images",Integer.class)).thenReturn(1);
    assertEquals("public_backup_required",assertThrows(ApiException.class,()->service.restoreBackup(Map.of("schemaVersion","2.0","tables",Map.of()))).getErrorCode());
    verify(jdbc,never()).execute("SET FOREIGN_KEY_CHECKS=0");
  }
  @Test void latestBackupRequiresAllPublicContentTables(){
    JdbcTemplate jdbc=mock(JdbcTemplate.class);var service=admin(jdbc);
    assertThrows(ApiException.class,()->service.restoreBackup(Map.of("schemaVersion","2.8","tables",Map.of("gcw_public_contents",List.of()))));
    verify(jdbc,never()).execute("SET FOREIGN_KEY_CHECKS=0");
  }

  @Test void newBackupRequiresBothTablesAndRestoresBlobsFirst() {
    JdbcTemplate jdbc=mock(JdbcTemplate.class); var service=admin(jdbc);
    assertThrows(ApiException.class,()->service.restoreBackup(Map.of("schemaVersion","2.1","tables",Map.of())));
    assertThrows(ApiException.class,()->service.restoreBackup(Map.of("schemaVersion","2.1","tables",Map.of("gcw_files",List.of()))));
    service.restoreBackup(Map.of("schemaVersion","2.1","tables",Map.of("gcw_file_blobs",List.of(Map.of("id",1)),"gcw_files",List.of(Map.of("id",2)))));
    var order=inOrder(jdbc);
    order.verify(jdbc).update("DELETE FROM gcw_files");
    order.verify(jdbc).update("DELETE FROM gcw_file_blobs");
    order.verify(jdbc).update(eq("INSERT INTO `gcw_file_blobs`(`id`) VALUES(?)"),any(Object[].class));
    order.verify(jdbc).update(eq("INSERT INTO `gcw_files`(`id`) VALUES(?)"),any(Object[].class));
  }

  @Test void exportedBackupIncludesFileTables() {
    JdbcTemplate jdbc=mock(JdbcTemplate.class);
    var backup=admin(jdbc).exportBackup();
    assertEquals("2.8",backup.get("schemaVersion"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_files"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_file_blobs"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_user_prefs"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_media_assets"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_public_contents"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_public_images"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_public_content_images"));
  }
  @Test void preferenceBackupIsRequiredInNewVersionAndRestoredWhenPresent(){
    JdbcTemplate jdbc=mock(JdbcTemplate.class);var service=admin(jdbc);
    assertThrows(ApiException.class,()->service.restoreBackup(Map.of("schemaVersion","2.2","tables",Map.of("gcw_files",List.of(),"gcw_file_blobs",List.of()))));
    service.restoreBackup(Map.of("schemaVersion","2.2","tables",Map.of("gcw_files",List.of(),"gcw_file_blobs",List.of(),"gcw_user_prefs",List.of(Map.of("user_id","alice")))));
    verify(jdbc).update("DELETE FROM gcw_user_prefs");
    verify(jdbc).update(startsWith("INSERT INTO "),any(Object[].class));
  }
}
