package com.growthclub.appearance;

import com.growthclub.common.*;
import com.growthclub.security.AuthPrincipal;
import com.growthclub.service.AdminService;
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
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.growthclub.appearance.AppearanceContract.map;

@SpringBootTest(properties={"app.admin.password=","app.media.enabled=false"})
@EnabledIfEnvironmentVariable(named="GCW_APPEARANCE_TEST_DB_URL",matches=".+")
class AppearanceIntegrationTest {
  @Autowired AppearanceService themes;
  @Autowired AppearanceContract contract;
  @Autowired JdbcTemplate jdbc;
  @Autowired AdminService admin;
  static Path upload;
  @DynamicPropertySource static void settings(DynamicPropertyRegistry props)throws Exception {
    String url=System.getenv("GCW_APPEARANCE_TEST_DB_URL");if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_appearance_test"))throw new IllegalArgumentException("Requires isolated local gcw_appearance_test database");
    upload=Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")),"appearance-files-");props.add("spring.datasource.url",()->url);props.add("spring.datasource.username",()->"gcw_test");props.add("spring.datasource.password",()->"gcw_test_only");props.add("app.storage.upload-path",()->upload.toString());
  }
  static void login(String role){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("appearance-admin","admin",role,"Appearance tester"),null,List.of()));}
  @BeforeEach void reset(){login("admin");jdbc.update("DELETE FROM gcw_appearance_images");jdbc.update("DELETE FROM gcw_appearance_themes");themes.validateRestoredConfiguration(false);}
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  String id(Map<String,Object> detail){return Maps.text(map(detail.get("theme")).get("id"));}
  long rev(Map<String,Object> detail){return Maps.longValue(map(detail.get("theme")).get("revision"));}
  Map<String,Object> draft(){return themes.create(Maps.map("name","Orange test","copyFrom","orange-light-v1.3"));}
  Map<String,Object> activate(String id,long revision){themes.publish(id,Map.of("revision",revision));var p=themes.preview(id,revision);return themes.activate(id,Maps.map("revision",revision,"previewHash",p.get("previewHash"),"activeVersion",map(themes.list().get("active")).get("version")));}
  @Test void publishingFreezesVersionWithoutActivationAndCanBeRetried(){
    var d=draft();String id=id(d);var before=themes.active();var config=map(themes.list().get("active"));
    var p=themes.preview(id,1);
    assertEquals("appearance_publish_required",assertThrows(ApiException.class,()->themes.activate(id,Map.of("revision",1))).getErrorCode());
    assertEquals(409,assertThrows(ApiException.class,()->themes.publish(id,Map.of("revision",99))).getStatus());
    var published=themes.publish(id,Map.of("revision",1));
    assertEquals("published",map(published.get("theme")).get("status"));assertEquals(before,themes.active());assertEquals(config,map(themes.list().get("active")));
    assertThrows(ApiException.class,()->themes.save(id,Maps.map("revision",1,"definition",d.get("definition"))));
    themes.publish(id,Map.of("revision",1));assertEquals(before,themes.active());
    var fresh=themes.preview(id,1);assertEquals(p.get("appearance"),fresh.get("appearance"));
    themes.activate(id,Maps.map("revision",1,"previewHash",fresh.get("previewHash"),"activeVersion",config.get("version")));assertEquals(id,themes.active().get("id"));
  }
  @Test void publishedThemeStillRequiresFreshPreviewAndPublicationChecksPermissions(){
    var d=draft();String id=id(d);login("assistant");
    assertEquals(403,assertThrows(ApiException.class,()->themes.publish(id,Map.of("revision",1))).getStatus());
    login("admin");themes.publish(id,Map.of("revision",1));
    assertEquals("appearance_preview_required",assertThrows(ApiException.class,()->themes.activate(id,Maps.map("revision",1,"activeVersion",map(themes.list().get("active")).get("version")))).getErrorCode());
  }
  @Test void baselineHasBothPresetsAndNoBusinessMutation(){assertEquals("forest-original-v1",themes.active().get("id"));assertEquals(2,((List<?>)themes.list().get("themes")).size());long badges=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_user_badges",Long.class);activate("orange-light-v1.3",1);assertEquals("orange-light-v1.3",themes.active().get("id"));assertEquals(badges,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_user_badges",Long.class));activate("forest-original-v1",1);assertEquals("orange-light-v1.3",map(themes.list().get("active")).get("previousThemeId"));}
  @Test void deletingDraftAndPublishedThemePreservesSharedImagesAndCurrentAppearance()throws Exception{
    var original=themes.importZip(new MockMultipartFile("file","theme.zip","application/zip",themes.exportZip("orange-light-v1.3")));
    String id=id(original);var copied=themes.create(Maps.map("name","Surviving copy","copyFrom",id));var before=themes.active();
    int files=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_files",Integer.class),blobs=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_file_blobs",Integer.class);
    themes.publish(id,Map.of("revision",1));themes.delete(id,1);
    assertEquals(before,themes.active());assertEquals(404,assertThrows(ApiException.class,()->themes.detail(id)).getStatus());
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_appearance_images WHERE theme_id=?",Integer.class,id));
    assertEquals(files,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_files",Integer.class));assertEquals(blobs,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_file_blobs",Integer.class));
    assertDoesNotThrow(()->themes.preview(id(copied),1));assertDoesNotThrow(()->themes.exportZip(id(copied)));
    themes.delete(id(copied),1);assertEquals(2,((List<?>)themes.list().get("themes")).size());
    assertEquals(404,assertThrows(ApiException.class,()->themes.delete(id,1)).getStatus());
  }
  @Test void deletionProtectsActiveBuiltinsPermissionsAndStaleVersions(){
    var d=draft();String id=id(d);
    assertEquals(409,assertThrows(ApiException.class,()->themes.delete(id,2)).getStatus());
    login("assistant");assertEquals(403,assertThrows(ApiException.class,()->themes.delete(id,1)).getStatus());login("admin");
    assertEquals("appearance_active",assertThrows(ApiException.class,()->themes.delete("forest-original-v1",1)).getErrorCode());
    assertEquals("appearance_builtin",assertThrows(ApiException.class,()->themes.delete("orange-light-v1.3",1)).getErrorCode());
    activate(id,1);assertEquals("appearance_active",assertThrows(ApiException.class,()->themes.delete(id,1)).getErrorCode());
    activate("forest-original-v1",1);var before=themes.active();themes.delete(id,1);
    assertEquals(before,themes.active());assertNull(map(themes.list().get("active")).get("previousThemeId"));
  }
  @Test void deletionRollsBackItsChangesIfDatabaseRejectsTheFinalDelete(){
    var d=draft();String id=id(d);
    jdbc.execute("CREATE TABLE gcw_test_appearance_delete (theme_id VARCHAR(36) PRIMARY KEY, FOREIGN KEY (theme_id) REFERENCES gcw_appearance_themes(id)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci");
    jdbc.update("INSERT INTO gcw_test_appearance_delete VALUES(?)",id);
    try{assertThrows(org.springframework.dao.DataAccessException.class,()->themes.delete(id,1));assertEquals(id,id(themes.detail(id)));}
    finally{jdbc.execute("DROP TABLE gcw_test_appearance_delete");}
  }
  @Test void deletionRacingActivationNeverLeavesMissingActiveTheme()throws Exception{
    var d=draft();String id=id(d);themes.publish(id,Map.of("revision",1));var p=themes.preview(id,1);var version=map(themes.list().get("active")).get("version");
    var ready=new java.util.concurrent.CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
    try{
      var activate=pool.submit(()->{login("admin");try{ready.await();themes.activate(id,Maps.map("revision",1,"previewHash",p.get("previewHash"),"activeVersion",version));return true;}catch(ApiException e){assertEquals(404,e.getStatus());return false;}finally{logout();}});
      var delete=pool.submit(()->{login("admin");try{ready.await();themes.delete(id,1);return true;}catch(ApiException e){assertEquals("appearance_active",e.getErrorCode());return false;}finally{logout();}});
      ready.countDown();assertNotEquals(activate.get(10,java.util.concurrent.TimeUnit.SECONDS),delete.get(10,java.util.concurrent.TimeUnit.SECONDS));assertNotNull(themes.active().get("id"));
    }finally{pool.shutdownNow();}
  }
  @Test void savedPreviewAndOptimisticActivationAreRequired(){var d=draft();String id=id(d);assertEquals("appearance_publish_required",assertThrows(ApiException.class,()->themes.activate(id,Map.of("revision",1))).getErrorCode());var p=themes.preview(id,1);var definition=map(d.get("definition"));definition.put("name","Updated");themes.save(id,Maps.map("revision",1,"definition",definition));assertThrows(ApiException.class,()->themes.activate(id,Maps.map("revision",2,"previewHash",p.get("previewHash"))));assertThrows(ApiException.class,()->themes.save(id,Maps.map("revision",1,"definition",definition)));activate(id,2);assertThrows(ApiException.class,()->themes.save(id,Maps.map("revision",2,"definition",definition)));}
  @Test void exportedPackageCanBeInspectedImportedAndActivated()throws Exception {
    byte[] zip=themes.exportZip("orange-light-v1.3");
    var file=new MockMultipartFile("file","orange.zip","application/zip",zip);
    var report=themes.inspect(file);
    assertEquals(2,((List<?>)report.get("entries")).size(),"Export contains both artwork files");
    var imported=themes.importZip(file);
    assertEquals(2,((List<?>)imported.get("images")).size(),"Import registers both artwork files");
    assertEquals("forest-original-v1",themes.active().get("id"));
    var active=activate(id(imported),1);
    assertEquals(map(contract.preset("orange-light-v1.3").get("tokens")),map(active.get("tokens")));
    assertEquals(2,((Map<?,?>)active.get("assets")).size(),"Activation exposes both artwork slots");
    var second=themes.importZip(new MockMultipartFile("file","again.zip","application/zip",themes.exportZip(id(imported))));
    assertEquals(map(imported.get("definition")).get("tokens"),map(second.get("definition")).get("tokens"));
  }
  @Test void singleUploadValidatesSlotAndPreservesImmutablePublishedImage()throws Exception{var d=draft();String id=id(d);var image=new MockMultipartFile("file","tree.png","image/png",AppearanceContractTest.png(360,390));var result=themes.upload(id,1,"member.heroTree",image);assertEquals(2,rev(result));assertThrows(ApiException.class,()->themes.upload(id,1,"member.heroTree",image));assertThrows(ApiException.class,()->themes.upload(id,2,"member.growthGift",image));assertThrows(ApiException.class,()->themes.upload(id,2,"unknown",image));activate(id,2);assertThrows(ApiException.class,()->themes.upload(id,2,"member.heroTree",image));}
  @Test void otherThemesImagesAndGenericConfigCannotBypassValidation()throws Exception{var one=draft();var updated=themes.upload(id(one),1,"member.heroTree",new MockMultipartFile("file","tree.png","image/png",AppearanceContractTest.png(360,390)));var second=draft();var def=map(second.get("definition"));def.put("assets",map(updated.get("definition")).get("assets"));assertThrows(ApiException.class,()->themes.save(id(second),Maps.map("revision",1,"definition",def)));assertThrows(ApiException.class,()->admin.saveConfig(AppearanceService.CONFIG_KEY,Map.of()));}
  @Test void invalidImportDoesNotRegisterThemeOrImages()throws Exception{int before=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_appearance_themes",Integer.class);var def=Maps.map("schemaVersion",1,"name","bad","basePreset","orange-light-v1.3","assets",Map.of("member.heroTree","assets/missing.png"));byte[] zip=AppearanceContractTest.zip(Map.of("theme.json",new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsBytes(def)));assertThrows(ApiException.class,()->themes.importZip(new MockMultipartFile("file","bad.zip","application/zip",zip)));assertEquals(before,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_appearance_themes",Integer.class));}
  @Test void missingBytesBlockActivationAndPermissionsAreEnforced()throws Exception{var d=themes.importZip(new MockMultipartFile("file","theme.zip","application/zip",themes.exportZip("orange-light-v1.3")));var path=jdbc.queryForObject("SELECT b.storage_path FROM gcw_appearance_images i JOIN gcw_files f ON f.id=i.file_id JOIN gcw_file_blobs b ON b.id=f.blob_id WHERE i.theme_id=? LIMIT 1",String.class,id(d));Files.delete(upload.resolve(path));assertThrows(ApiException.class,()->themes.preview(id(d),1));login("assistant");assertEquals(403,assertThrows(ApiException.class,()->themes.list()).getStatus());assertThrows(ApiException.class,()->themes.exportZip("orange-light-v1.3"));assertEquals("forest-original-v1",themes.active().get("id"));}
  @Test void backupRestoresThemeDependenciesAndOldBackupUsesForest()throws Exception{
    var d=themes.importZip(new MockMultipartFile("file","theme.zip","application/zip",themes.exportZip("orange-light-v1.3")));
    activate(id(d),1);
    long version=Maps.longValue(themes.active().get("version"));
    var backup=admin.exportBackup();assertEquals("2.10",backup.get("schemaVersion"));
    admin.restoreBackup(backup);
    assertEquals(id(d),themes.active().get("id"));
    assertTrue(Maps.longValue(themes.active().get("version"))>version,"Restore must invalidate cached client snapshots");
    assertNull(map(themes.detail(id(d)).get("theme")).get("previewHash"),"Restore invalidates earlier previews");
    var old=admin.exportBackup();old.put("schemaVersion","2.5");map(old.get("tables")).keySet().removeIf(k->k.startsWith("gcw_qa_"));map(old.get("tables")).remove("gcw_appearance_themes");map(old.get("tables")).remove("gcw_appearance_images");
    map(old.get("tables")).keySet().removeIf(k->k.startsWith("gcw_public_"));
    map(old.get("tables")).keySet().removeIf(k->k.startsWith("gcw_vod_")||k.equals("gcw_video_imports")||k.equals("gcw_media_deletions"));
    for(String table:List.of("gcw_public_content_images","gcw_public_images","gcw_public_contents"))jdbc.update("DELETE FROM "+table);
    admin.restoreBackup(old);assertEquals("forest-original-v1",themes.active().get("id"));
  }
  @Test void competingActivationsCannotSilentlyOverwriteEachOther()throws Exception{var one=draft();var two=draft();themes.publish(id(one),Map.of("revision",1));themes.publish(id(two),Map.of("revision",1));var p=themes.preview(id(one),1);var q=themes.preview(id(two),1);var active=map(themes.list().get("active")).get("version");var pool=Executors.newFixedThreadPool(2);try{var outcomes=pool.invokeAll(List.<Callable<Boolean>>of(()->attempt(one,p,active),()->attempt(two,q,active)));assertEquals(1,outcomes.stream().filter(f->{try{return f.get();}catch(Exception e){throw new RuntimeException(e);}}).count());}finally{pool.shutdownNow();}}
  boolean attempt(Map<String,Object> d,Map<String,Object> preview,Object active){login("admin");try{themes.activate(id(d),Maps.map("revision",1,"previewHash",preview.get("previewHash"),"activeVersion",active));return true;}catch(ApiException e){assertEquals(409,e.getStatus());return false;}finally{logout();}}
}
