package com.growthclub.badges;

import com.growthclub.common.*;
import com.growthclub.security.AuthPrincipal;
import com.growthclub.service.AdminService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password=","app.media.enabled=false"})
@EnabledIfEnvironmentVariable(named="GCW_BADGE_TEST_DB_URL",matches=".+")
class BadgeThemeIntegrationTest {
  @Autowired BadgeThemeService themes;
  @Autowired AdminService admin;
  @Autowired com.growthclub.service.GrowthService growth;
  @Autowired JdbcTemplate jdbc;
  static Path upload;
  @DynamicPropertySource static void settings(DynamicPropertyRegistry props)throws Exception {
    String url=System.getenv("GCW_BADGE_TEST_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_badge_test"))throw new IllegalArgumentException("Requires isolated local gcw_badge_test database");
    Flyway.configure().dataSource(url,"gcw_test","gcw_test_only").target("10").load().migrate();
    upload=Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")),"badge-files-");
    props.add("spring.datasource.url",()->url);props.add("spring.datasource.username",()->"gcw_test");props.add("spring.datasource.password",()->"gcw_test_only");props.add("app.storage.upload-path",()->upload.toString());
  }
  static void login(String id,String role){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal(id,"admin",role,"Theme tester"),null,List.of()));}
  @BeforeEach void reset(){
    login("badge-admin","admin");
    for(String table:List.of("gcw_badge_theme_imports","gcw_badge_theme_slots","gcw_badge_theme_images","gcw_badge_themes"))jdbc.update("DELETE FROM "+table);
    jdbc.update("DELETE FROM gcw_badges WHERE `key`='theme-extra'");
    jdbc.update("UPDATE gcw_badges SET enabled=1");
    themes.validateRestoredConfiguration(false);
  }
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  Map<String,Object> draft(){return themes.create(Maps.map("name","Test theme","copyFrom","builtin"));}
  @SuppressWarnings("unchecked") static Map<String,Object> map(Object value){return (Map<String,Object>)value;}
  @SuppressWarnings("unchecked") static List<Map<String,Object>> list(Object value){return (List<Map<String,Object>>)value;}
  String id(Map<String,Object> detail){return Maps.text(map(detail.get("theme")).get("id"));}
  long revision(Map<String,Object> detail){return Maps.longValue(map(detail.get("theme")).get("revision"));}
  static void sameReport(Map<String,Object> a,Map<String,Object> b){assertEquals(a.get("entries"),b.get("entries"));assertEquals(Maps.longValue(a.get("revision")),Maps.longValue(b.get("revision")));}
  Map<String,Object> upload(String id,String request,long revision,String name,byte[] bytes,boolean zip){return themes.upload(id,new MockMultipartFile("file",name,zip?"application/zip":"image/png",bytes),request,revision,zip);}
  Map<String,Object> activate(String id,long revision){themes.publish(id,Map.of("revision",revision));var preview=themes.preview(id,revision);return themes.activate(id,Maps.map("revision",revision,"previewCatalogHash",preview.get("previewCatalogHash")));}
  @Test void upgradeRetainsNineBadgesAndBuiltinProjection(){assertEquals(9,list(themes.memberProjection().get("badgeCatalog")).size());assertEquals("builtin",map(themes.memberProjection().get("badgeTheme")).get("id"));}
  @Test void deletingThemeRemovesOwnedRowsButPreservesCopiesAndSharedFiles()throws Exception{
    var d=draft();String id=id(d);var imported=upload(id,"delete-test-image",1,"第一步.png",BadgeArtworkTest.png(256,256,true,true),false);
    var slots=list(themes.detail(id).get("slots"));var first=slots.stream().filter(s->"first".equals(s.get("key"))).findFirst().orElseThrow();first.put("imageId",list(imported.get("entries")).getFirst().get("imageId"));first.put("builtinPath",null);
    themes.save(id,Maps.map("name","Delete test","revision",2,"slots",slots));var copied=themes.create(Maps.map("name","Surviving copy","copyFrom",id));themes.publish(id,Map.of("revision",3));
    var before=themes.memberProjection();int files=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_files",Integer.class),blobs=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_file_blobs",Integer.class);
    themes.delete(id,3);assertEquals(before,themes.memberProjection());assertEquals(404,assertThrows(ApiException.class,()->themes.detail(id)).getStatus());
    for(String table:List.of("gcw_badge_theme_imports","gcw_badge_theme_slots","gcw_badge_theme_images"))assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE theme_id=?",Integer.class,id));
    assertEquals(files,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_files",Integer.class));assertEquals(blobs,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_file_blobs",Integer.class));
    assertDoesNotThrow(()->themes.preview(id(copied),1));themes.delete(id(copied),1);assertEquals(1,list(themes.list().get("themes")).size());
  }
  @Test void deletionProtectsActiveBuiltinPermissionsAndStaleVersions(){
    var d=draft();String id=id(d);assertEquals(409,assertThrows(ApiException.class,()->themes.delete(id,2)).getStatus());
    login("no-rights","assistant");assertEquals(403,assertThrows(ApiException.class,()->themes.delete(id,1)).getStatus());login("badge-admin","admin");
    assertEquals("badge_theme_active",assertThrows(ApiException.class,()->themes.delete("builtin",1)).getErrorCode());
    activate(id,1);assertEquals("badge_theme_builtin",assertThrows(ApiException.class,()->themes.delete("builtin",1)).getErrorCode());
    assertEquals("badge_theme_active",assertThrows(ApiException.class,()->themes.delete(id,1)).getErrorCode());
    activate("builtin",1);themes.delete(id,1);assertEquals(404,assertThrows(ApiException.class,()->themes.delete(id,1)).getStatus());
  }
  @Test void failedDeletionRollsBackOwnedImageAndSlotRemoval()throws Exception{
    var d=draft();String id=id(d);upload(id,"rollback-delete-image",1,"第一步.png",BadgeArtworkTest.png(256,256,true,true),false);
    jdbc.execute("CREATE TABLE gcw_test_badge_delete (theme_id VARCHAR(36) PRIMARY KEY, FOREIGN KEY (theme_id) REFERENCES gcw_badge_themes(id)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci");
    jdbc.update("INSERT INTO gcw_test_badge_delete VALUES(?)",id);
    try{assertThrows(org.springframework.dao.DataAccessException.class,()->themes.delete(id,2));assertEquals(1,list(themes.detail(id).get("images")).size());assertEquals(9,list(themes.detail(id).get("slots")).size());assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_badge_theme_imports WHERE theme_id=?",Integer.class,id));}
    finally{jdbc.execute("DROP TABLE gcw_test_badge_delete");}
  }
  @Test void deletionRacingActivationPreservesAnExistingActiveTheme()throws Exception{
    var d=draft();String id=id(d);themes.publish(id,Map.of("revision",1));var p=themes.preview(id,1);var ready=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
    try{
      var activate=pool.submit(()->{login("activate-admin","admin");try{ready.await();themes.activate(id,Maps.map("revision",1,"previewCatalogHash",p.get("previewCatalogHash")));return true;}catch(ApiException e){assertEquals(404,e.getStatus());return false;}finally{logout();}});
      var delete=pool.submit(()->{login("delete-admin","admin");try{ready.await();themes.delete(id,1);return true;}catch(ApiException e){assertEquals("badge_theme_active",e.getErrorCode());return false;}finally{logout();}});
      ready.countDown();assertNotEquals(activate.get(10,TimeUnit.SECONDS),delete.get(10,TimeUnit.SECONDS));assertNotNull(themes.memberProjection().get("badgeTheme"));
    }finally{pool.shutdownNow();}
  }
  @Test void publishingLeavesCurrentBadgeThemeUntouchedAndPreviewRemainsAvailable(){
    var d=draft();String id=id(d);var before=themes.memberProjection();var active=map(themes.list().get("active"));
    assertEquals(409,assertThrows(ApiException.class,()->themes.publish(id,Map.of("revision",99))).getStatus());
    themes.publish(id,Map.of("revision",1));assertEquals("published",map(themes.detail(id).get("theme")).get("status"));
    assertEquals(before,themes.memberProjection());assertEquals(active,map(themes.list().get("active")));
    assertThrows(ApiException.class,()->themes.activate(id,Map.of("revision",1)));
    assertThrows(ApiException.class,()->themes.save(id,Maps.map("revision",1,"name","changed","slots",d.get("slots"))));
    themes.publish(id,Map.of("revision",1));assertEquals(before,themes.memberProjection());
    var preview=themes.preview(id,1);assertEquals(d.get("slots"),preview.get("slots"));
    themes.activate(id,Maps.map("revision",1,"previewCatalogHash",preview.get("previewCatalogHash")));
    assertEquals(id,map(themes.memberProjection().get("badgeTheme")).get("id"));
  }
  @Test void publicationRejectsMissingArtworkAndUnauthorizedStaff(){
    var d=draft();String id=id(d);var slots=list(d.get("slots"));
    slots.getFirst().put("imageId",null);slots.getFirst().put("builtinPath",null);
    themes.save(id,Maps.map("name","Incomplete theme","revision",1,"slots",slots));
    var before=map(themes.list().get("active"));
    assertEquals("badge_artwork_missing",assertThrows(ApiException.class,()->themes.publish(id,Map.of("revision",2))).getErrorCode());
    assertEquals("draft",map(themes.detail(id).get("theme")).get("status"));assertEquals(before,map(themes.list().get("active")));
    login("no-rights","assistant");assertEquals(403,assertThrows(ApiException.class,()->themes.publish(id,Map.of("revision",2))).getStatus());
  }
  @Test void publishedThemeCannotUsePreviewOfOldBadgeRules(){
    var d=draft();String id=id(d);themes.publish(id,Map.of("revision",1));var p=themes.preview(id,1);
    jdbc.update("UPDATE gcw_badges SET description=? WHERE `key`='first'",UUID.randomUUID().toString());
    assertEquals("badge_preview_required",assertThrows(ApiException.class,()->themes.activate(id,Maps.map("revision",1,"previewCatalogHash",p.get("previewCatalogHash")))).getErrorCode());
    assertEquals("builtin",map(themes.list().get("active")).get("themeId"));
  }
  @Test void activationRequiresSavedPreviewAndMakesThemeImmutable(){
    var d=draft();String id=id(d);assertEquals("badge_publish_required",assertThrows(ApiException.class,()->themes.activate(id,Map.of("revision",1))).getErrorCode());
    long before=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_user_badges",Long.class);activate(id,1);assertEquals(before,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_user_badges",Long.class));
    assertEquals("theme_immutable",assertThrows(ApiException.class,()->themes.save(id,Maps.map("revision",1))).getErrorCode());
    long v=Maps.longValue(map(themes.list().get("active")).get("version"));activate("builtin",1);assertTrue(Maps.longValue(map(themes.list().get("active")).get("version"))>v);
  }
  @Test void saveMappingChecksRevisionOwnershipAndCompleteness(){
    var d=draft();String id=id(d);var slots=list(d.get("slots"));
    assertEquals(409,assertThrows(ApiException.class,()->themes.save(id,Maps.map("name","x","revision",7,"slots",slots))).getStatus());
    assertEquals(409,assertThrows(ApiException.class,()->themes.save(id,Maps.map("name","x","revision",1,"slots",List.of()))).getStatus());
    var invalid=new ArrayList<>(slots);invalid.set(0,Maps.map("key",slots.getFirst().get("key"),"imageId","not-in-theme"));
    assertThrows(ApiException.class,()->themes.save(id,Maps.map("name","x","revision",1,"slots",invalid)));
    themes.save(id,Maps.map("name","saved","revision",1,"slots",slots));assertEquals(2,revision(themes.detail(id)));
  }
  @Test void zipReportsConflictsAndNeverChangesSlotsBeforeConfirmation()throws Exception {
    var d=draft();String id=id(d);var bytes=BadgeArtworkTest.png(256,256,true,true);var entries=new LinkedHashMap<String,byte[]>();entries.put("a/01-第一步.png",bytes);entries.put("b/第一步.png",bytes);entries.put("01-心中有梦.png",bytes);entries.put("未命名.png",bytes);entries.put("bad.png","invalid".getBytes());entries.put("overview.jpg",bytes);
    int blobs=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_file_blobs",Integer.class);
    byte[] zip=BadgeArtworkTest.zip(entries,StandardCharsets.UTF_8);var report=upload(id,"zip-request-001",1,"theme.zip",zip,true);var rows=list(report.get("entries"));
    assertEquals(2,rows.stream().filter(e->"conflict".equals(e.get("status"))).count());assertEquals(1,rows.stream().filter(e->"matched".equals(e.get("status"))).count());
    assertEquals(d.get("slots"),themes.detail(id).get("slots"));
    sameReport(report,upload(id,"zip-request-001",1,"theme.zip",zip,true));assertEquals(4,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_badge_theme_images WHERE theme_id=?",Integer.class,id));
    assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_file_blobs",Integer.class)<=blobs+1);
    var other=draft();login("other-admin","admin");upload(id(other),"single-request-01",1,"first.png",bytes,false);
    assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_file_blobs",Integer.class)<=blobs+1);
  }
  @Test void structuralFailureIsAtomicAndTemporaryFileIsCleaned()throws Exception {
    var d=draft();String id=id(d);int before=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_files",Integer.class);
    var zip=BadgeArtworkTest.zip(Map.of("第一步.png",BadgeArtworkTest.png(256,256,true,true),"../unsafe.png",new byte[0]),StandardCharsets.UTF_8);
    assertThrows(ApiException.class,()->upload(id,"bad-zip-request",1,"bad.zip",zip,true));assertEquals(1,revision(themes.detail(id)));assertEquals(before,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_files",Integer.class));
    try(var files=Files.list(upload.resolve(".staging"))){assertEquals(0,files.count());}
  }
  @Test void stalePreviewAndMissingFileCannotActivate()throws Exception {
    var d=draft();String id=id(d);var p=themes.preview(id,1);jdbc.update("UPDATE gcw_badges SET description=? WHERE `key`='first'",UUID.randomUUID().toString());
    assertThrows(ApiException.class,()->themes.activate(id,Maps.map("revision",1,"previewCatalogHash",p.get("previewCatalogHash"))));
    var imported=upload(id,"single-missing-01",1,"第一步.png",BadgeArtworkTest.png(256,256,true,true),false);String image=Maps.text(list(imported.get("entries")).getFirst().get("imageId"));
    var slots=list(d.get("slots"));for(var slot:slots)if("first".equals(slot.get("key"))){slot.put("imageId",image);slot.put("builtinPath",null);}themes.save(id,Maps.map("name","missing","revision",2,"slots",slots));
    var file=jdbc.queryForMap("SELECT b.storage_path FROM gcw_file_blobs b JOIN gcw_files f ON f.blob_id=b.id JOIN gcw_badge_theme_images i ON i.file_id=f.id WHERE i.id=?",image);Files.delete(upload.resolve(Maps.text(file.get("storage_path"))));
    var preview=themes.preview(id,3);assertTrue(listOrStrings(preview.get("missing")).contains("第一步"));assertThrows(ApiException.class,()->themes.activate(id,Maps.map("revision",3,"previewCatalogHash",preview.get("previewCatalogHash"))));
  }
  static List<?> listOrStrings(Object value){return (List<?>)value;}
  @Test void newBadgeStartsDisabledAndRequiresActiveThemeCoverage(){
    admin.saveBadge(Maps.map("key","theme-extra","name","新徽章","enabled",true));assertEquals(0,jdbc.queryForObject("SELECT enabled FROM gcw_badges WHERE `key`='theme-extra'",Integer.class));
    assertEquals("badge_artwork_missing",assertThrows(ApiException.class,()->admin.saveBadge(Maps.map("key","theme-extra","name","新徽章","enabled",true))).getErrorCode());
    assertThrows(ApiException.class,()->admin.saveConfig(BadgeThemeService.CONFIG_KEY,Map.of()));
  }
  @Test void additionalEnabledBadgeBlocksRestoreOfAnIncompleteOlderTheme()throws Exception {
    admin.saveBadge(Maps.map("key","theme-extra","name","新徽章","hidden",true));
    var d=draft();String id=id(d);var imported=upload(id,"extra-badge-image",1,"新徽章.png",BadgeArtworkTest.png(256,256,true,true),false);
    var mapping=new ArrayList<>(list(d.get("slots")));mapping.add(Maps.map("key","theme-extra","imageId",list(imported.get("entries")).getFirst().get("imageId")));
    themes.save(id,Maps.map("name","Extended theme","revision",2,"slots",mapping));activate(id,3);
    admin.saveBadge(Maps.map("key","theme-extra","name","新徽章","hidden",true,"enabled",true));
    var old=themes.preview("builtin",1);assertTrue(listOrStrings(old.get("missing")).contains("新徽章"));
    assertEquals("badge_artwork_missing",assertThrows(ApiException.class,()->themes.activate("builtin",Maps.map("revision",1,"previewCatalogHash",old.get("previewCatalogHash")))).getErrorCode());
    assertEquals(id,map(themes.list().get("active")).get("themeId"));
  }
  @Test void requestCannotBeReusedForDifferentPayloadAndOtherThemeImagesCannotBeMapped()throws Exception {
    var d=draft();String id=id(d);byte[] bytes=BadgeArtworkTest.png(256,256,true,true);
    var result=upload(id,"same-request-key",1,"第一步.png",bytes,false);
    assertEquals(409,assertThrows(ApiException.class,()->upload(id,"same-request-key",1,"other.png",bytes,false)).getStatus());
    var other=draft();var slots=list(other.get("slots"));slots.getFirst().put("imageId",list(result.get("entries")).getFirst().get("imageId"));slots.getFirst().put("builtinPath",null);
    assertThrows(ApiException.class,()->themes.save(id(other),Maps.map("name","cross-theme","revision",1,"slots",slots)));
  }
  @Test void concurrentDuplicateRequestProducesOneCandidate()throws Exception {
    String id=id(draft());byte[] bytes=BadgeArtworkTest.png(256,256,true,true);var pool=Executors.newFixedThreadPool(2);
    try{Callable<Map<String,Object>> work=()->{login("same-admin","admin");try{return upload(id,"parallel-request",1,"第一步.png",bytes,false);}finally{logout();}};var results=pool.invokeAll(List.of(work,work));sameReport(results.get(0).get(),results.get(1).get());assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_badge_theme_images WHERE theme_id=?",Integer.class,id));}finally{pool.shutdownNow();}
  }
  @Test void managementPermissionIsEnforced(){login("no-rights","assistant");assertEquals(403,assertThrows(ApiException.class,()->themes.list()).getStatus());assertThrows(ApiException.class,()->themes.create(Map.of("name","forbidden")));}
  @Test void additionalBadgeIsAwardedByExistingRulesAndUsesItsThemeImage()throws Exception {
    String user="badge-extension-"+UUID.randomUUID();
    jdbc.update("INSERT INTO gcw_profiles(user_id,member_no,display_name,archive) VALUES(?,?,?,?)",user,user,"Extension tester","{\"letter\":\"A real saved letter\"}");
    try {
      admin.saveBadge(Maps.map("key","theme-extra","name","新徽章","condition_kind","archive_letter"));
      var d=draft();String id=id(d);var imported=upload(id,"extension-artwork",1,"新徽章.png",BadgeArtworkTest.png(256,256,true,true),false);
      var mapping=new ArrayList<>(list(d.get("slots")));mapping.add(Maps.map("key","theme-extra","imageId",list(imported.get("entries")).getFirst().get("imageId")));
      themes.save(id,Maps.map("name","Extended theme","revision",2,"slots",mapping));activate(id,3);
      admin.saveBadge(Maps.map("key","theme-extra","name","新徽章","condition_kind","archive_letter","enabled",true));
      assertTrue(listOrStrings(growth.award(user,"letter","saved-letter").get("badges")).contains("theme-extra"));
      assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_user_badges WHERE user_id=? AND badge_key='theme-extra'",Integer.class,user));
      var projected=list(themes.memberProjection().get("badgeCatalog")).stream().filter(b->"theme-extra".equals(b.get("key"))).findFirst().orElseThrow();
      assertTrue(Maps.text(projected.get("artworkUrl")).contains("/api/files/public/"));
      activate(id,3);assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_user_badges WHERE user_id=? AND badge_key='theme-extra'",Integer.class,user));
    } finally {
      for(String table:List.of("gcw_user_badges","gcw_badge_boxes","gcw_points_ledger","gcw_activity_log"))jdbc.update("DELETE FROM "+table+" WHERE user_id=?",user);
      jdbc.update("DELETE FROM gcw_profiles WHERE user_id=?",user);
    }
  }
  @Test void newAndOldBackupRestoreKeepsFileMetadata()throws Exception {
    var d=draft();String id=id(d);upload(id,"backup-image-01",1,"第一步.png",BadgeArtworkTest.png(256,256,true,true),false);var backup=admin.exportBackup();assertEquals("2.10",backup.get("schemaVersion"));
    admin.restoreBackup(backup);assertEquals(1,list(themes.detail(id).get("images")).size());
    backup=admin.exportBackup();backup.put("schemaVersion","2.4");var tables=map(backup.get("tables"));tables.keySet().removeIf(k->k.startsWith("gcw_qa_"));tables.remove("gcw_appearance_themes");tables.remove("gcw_appearance_images");for(String t:List.of("gcw_badge_themes","gcw_badge_theme_images","gcw_badge_theme_slots","gcw_badge_theme_imports"))tables.remove(t);
    tables.keySet().removeIf(k->k.startsWith("gcw_public_"));
    tables.keySet().removeIf(k->k.startsWith("gcw_vod_")||k.equals("gcw_video_imports")||k.equals("gcw_media_deletions"));
    for(String table:List.of("gcw_public_content_images","gcw_public_images","gcw_public_contents"))jdbc.update("DELETE FROM "+table);
    admin.restoreBackup(backup);assertEquals("builtin",map(themes.list().get("active")).get("themeId"));assertEquals(9,list(themes.memberProjection().get("badgeCatalog")).size());
  }
}
