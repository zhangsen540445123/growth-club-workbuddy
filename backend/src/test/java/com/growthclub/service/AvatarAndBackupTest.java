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
    when(jdbc.queryForObject(anyString(),eq(Integer.class))).thenReturn(0);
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
    assertEquals("2.11",backup.get("schemaVersion"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_membership_applications"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_wechat_identities"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_media_deletions"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_files"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_file_blobs"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_user_prefs"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_media_assets"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_public_contents"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_public_images"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_public_content_images"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_vod_environment"));
    assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_video_imports"));
  }
  @Test void preferenceBackupIsRequiredInNewVersionAndRestoredWhenPresent(){
    JdbcTemplate jdbc=mock(JdbcTemplate.class);var service=admin(jdbc);
    assertThrows(ApiException.class,()->service.restoreBackup(Map.of("schemaVersion","2.2","tables",Map.of("gcw_files",List.of(),"gcw_file_blobs",List.of()))));
    service.restoreBackup(Map.of("schemaVersion","2.2","tables",Map.of("gcw_files",List.of(),"gcw_file_blobs",List.of(),"gcw_user_prefs",List.of(Map.of("user_id","alice")))));
    verify(jdbc).update("DELETE FROM gcw_user_prefs");
    verify(jdbc).update(startsWith("INSERT INTO "),any(Object[].class));
  }
  @Test void localVodBackupRequiresDedicatedUploadAndMatchingStorage(){
    var service=admin(mock(JdbcTemplate.class));
    var props=new com.growthclub.vod.VodProperties(true,"test","cn-shanghai","app-1000000","","","123","aacb547346d615b26f9f9aecaba4e4e0","oss",600,"","",21474836480L,7,false);
    org.springframework.test.util.ReflectionTestUtils.setField(service,"vodProperties",props);
    var tables=new HashMap<String,Object>();
    for(String t:List.of("gcw_vod_environment","gcw_vod_assets","gcw_video_imports","gcw_vod_parts","gcw_vod_events"))tables.put(t,List.of());
    tables.put("gcw_vod_environment",List.of(Map.of("environment","test","app_id","app-1000000")));
    tables.put("gcw_vod_assets",List.of(Map.of("id","asset","environment","test","app_id","app-1000000","state","IMPORTING","source_type","LOCAL_UPLOAD")));
    tables.put("gcw_video_imports",List.of(Map.of("id","job","asset_id","asset","environment","test","reference_id","growth-test-asset","state","ASSEMBLING","local_upload_id","upload","expected_bytes",16,"storage_location_id","disk")));
    assertThrows(ApiException.class,()->org.springframework.test.util.ReflectionTestUtils.invokeMethod(service,"validateVodBackup",tables,true));
    var upload=new HashMap<String,Object>(Map.of("id","upload","purpose","VOD_IMPORT","owner_id","vod-local:test:admin","expected_size",16,"storage_location_id","disk"));
    tables.put("gcw_media_uploads",List.of(upload));
    assertDoesNotThrow(()->org.springframework.test.util.ReflectionTestUtils.invokeMethod(service,"validateVodBackup",tables,true));
    for(var mismatch:Map.of("purpose","MEDIA_ASSET","owner_id","vod-local:prod:admin","expected_size",17,"storage_location_id","other").entrySet()){
      var original=upload.put(mismatch.getKey(),mismatch.getValue());
      assertThrows(ApiException.class,()->org.springframework.test.util.ReflectionTestUtils.invokeMethod(service,"validateVodBackup",tables,true));
      upload.put(mismatch.getKey(),original);
    }
  }
  @Test void vodBackupRequiresMatchingEnvironmentAndCompleteAssociations(){
    var service=admin(mock(JdbcTemplate.class));
    var props=new com.growthclub.vod.VodProperties(true,"test","cn-shanghai","app-1000000","","","123","aacb547346d615b26f9f9aecaba4e4e0","oss",600,"","",21474836480L,7,false);
    org.springframework.test.util.ReflectionTestUtils.setField(service,"vodProperties",props);
    var tables=new HashMap<String,Object>();
    for(String t:List.of("gcw_vod_environment","gcw_vod_assets","gcw_video_imports","gcw_vod_parts","gcw_vod_events"))tables.put(t,List.of());
    tables.put("gcw_vod_environment",List.of(Map.of("environment","test","app_id","app-1000000")));
    tables.put("gcw_vod_assets",List.of(Map.of("id","asset","environment","test","app_id","app-1000000","state","READY","meeting_record_id","record","record_file_id","file")));
    assertThrows(ApiException.class,()->org.springframework.test.util.ReflectionTestUtils.invokeMethod(service,"validateVodBackup",tables,true));
    tables.put("gcw_video_imports",List.of(Map.of("id","job","asset_id","asset","environment","prod","reference_id","growth-prod-asset")));
    assertThrows(ApiException.class,()->org.springframework.test.util.ReflectionTestUtils.invokeMethod(service,"validateVodBackup",tables,true));
    tables.put("gcw_video_imports",List.of(Map.of("id","job","asset_id","asset","environment","test","reference_id","growth-test-asset","state","READY")));
    assertDoesNotThrow(()->org.springframework.test.util.ReflectionTestUtils.invokeMethod(service,"validateVodBackup",tables,true));
    for(String state:List.of("UNAVAILABLE","CLOUD_DELETED")){
      tables.put("gcw_vod_assets",List.of(Map.of("id","asset","environment","test","app_id","app-1000000","state",state,"meeting_record_id","record","record_file_id","file")));
      assertDoesNotThrow(()->org.springframework.test.util.ReflectionTestUtils.invokeMethod(service,"validateVodBackup",tables,true));
    }
    tables.put("gcw_vod_assets",List.of(Map.of("id","asset","environment","test","app_id","app-1000000","state","invalid")));
    assertThrows(ApiException.class,()->org.springframework.test.util.ReflectionTestUtils.invokeMethod(service,"validateVodBackup",tables,true));
    tables.put("gcw_vod_assets",List.of(Map.of("id","asset","environment","test","app_id","app-1000000","state","READY","meeting_record_id","record","record_file_id","file")));
    tables.put("gcw_vod_events",List.of(Map.of("video_id","foreign-video","environment","prod")));
    assertThrows(ApiException.class,()->org.springframework.test.util.ReflectionTestUtils.invokeMethod(service,"validateVodBackup",tables,true));
  }
}
