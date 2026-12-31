package com.growthclub.storage;

import com.growthclub.common.ApiException;
import com.growthclub.common.JsonSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.config.AppProperties;
import com.growthclub.media.*;
import com.growthclub.mapper.*;
import com.growthclub.security.AuthPrincipal;
import com.growthclub.service.*;
import org.apache.ibatis.session.SqlSessionFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named="GCW_TEST_DB_URL", matches=".+")
class FileStorageIntegrationTest {
  static JdbcTemplate jdbc;
  static FileMapper files;
  static FileBlobMapper blobs;
  static DataSourceTransactionManager manager;
  static Path root;
  LocalStorageService storage;

  @BeforeAll static void database() throws Exception {
    String url=System.getenv("GCW_TEST_DB_URL");
    if (!url.startsWith("jdbc:mysql://127.0.0.1:") || !url.contains("/gcw_file_test"))
      throw new IllegalArgumentException("Tests require an isolated local gcw_file_test database");
    var data=new DriverManagerDataSource(url,"gcw_test","gcw_test_only");
    Flyway.configure().dataSource(data).target("3").load().migrate();
    jdbc=new JdbcTemplate(data);
    jdbc.update("INSERT INTO gcw_files(owner_user_id,kind,storage_path,access_key,visibility) VALUES('legacy','image','shared/legacy/growth-club-workbuddy/old.png','old-key','public')");
    Flyway.configure().dataSource(data).load().migrate();
    assertNull(jdbc.queryForMap("SELECT * FROM gcw_files WHERE access_key='old-key'").get("blob_id"));
    var config=new org.apache.ibatis.session.Configuration();
    config.setMapUnderscoreToCamelCase(true);
    config.addMapper(FileMapper.class); config.addMapper(FileBlobMapper.class);
    var factory=new SqlSessionFactoryBean(); factory.setDataSource(data); factory.setConfiguration(config);
    SqlSessionFactory sessions=factory.getObject();
    files=new SqlSessionTemplate(sessions).getMapper(FileMapper.class);
    blobs=new SqlSessionTemplate(sessions).getMapper(FileBlobMapper.class);
    manager=new DataSourceTransactionManager(data);
    root=Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")),"file-store-");
  }

  @BeforeEach void setup() {
    jdbc.update("DELETE FROM gcw_files"); jdbc.update("DELETE FROM gcw_file_blobs");
    storage=storage(root,files);
  }

  static AppProperties props(Path path) {
    return new AppProperties(null,null,null,new AppProperties.Storage("local",path.toString(),"https://example.test/api/files",2097152,104857600),null);
  }
  static LocalStorageService storage(Path path,FileMapper mapper) {
    var locations=new StorageLocations(props(path),new MediaProperties());
    var shared=new SharedBlobStore(jdbc,new DatabaseMutex(Objects.requireNonNull(manager.getDataSource())),locations,manager);
    return new LocalStorageService(props(path),mapper,shared,locations);
  }
  MockMultipartFile image(String name, String content) { return new MockMultipartFile("file",name,"image/png",content.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
  int count(String table) { return jdbc.queryForObject("SELECT COUNT(*) FROM "+table,Integer.class); }
  Path physical(Map<String,Object> upload) { return root.resolve((String)files.findByAccessKey((String)upload.get("key")).get("physicalPath")); }

  @Test void sameBytesKeepIndependentOwnersAndKeys() throws Exception {
    var a=storage.store("alice",image("one.png","same"),"public");
    var b=storage.store("bob",image("two.png","same"),"private");
    assertEquals(1,count("gcw_file_blobs")); assertEquals(2,count("gcw_files"));
    assertNotEquals(a.get("key"),b.get("key")); assertNotEquals(a.get("path"),b.get("path"));
    var row=files.findByAccessKey((String)b.get("key"));
    assertEquals("bob",row.get("ownerUserId")); assertEquals("private",row.get("visibility"));
    assertEquals("image/png",row.get("contentType"));
    try(var stream=storage.load(row).getInputStream()){assertEquals("same",new String(stream.readAllBytes()));}
    assertEquals(physical(a),physical(b));
    assertEquals("https://example.test/api/files/public/"+a.get("key"),a.get("url"));
    assertFalse(Files.exists(root.resolve((String)a.get("path"))));
    var different=storage.store("alice",image("one.png","diff"),"public");
    assertEquals(2,count("gcw_file_blobs")); assertNotEquals(physical(a),physical(different));
  }

  @Test void concurrentPublishersShareOnePhysicalFile() throws Exception {
    ExecutorService pool=Executors.newFixedThreadPool(8);
    try {
      var tasks=new ArrayList<Callable<Map<String,Object>>>();
      for(int i=0;i<16;i++){int n=i;tasks.add(()->storage.store("u"+n,image(n+".png","parallel"),"public"));}
      var futures=pool.invokeAll(tasks);
      var keys=new HashSet<>(); var paths=new HashSet<>();
      for(var f:futures){var value=f.get(30,TimeUnit.SECONDS);keys.add(value.get("key"));paths.add(physical(value));}
      assertEquals(16,keys.size()); assertEquals(1,paths.size());
      assertEquals(1,count("gcw_file_blobs")); assertEquals(16,count("gcw_files"));
      try(var staged=Files.list(root.resolve(".staging"))){assertEquals(0,staged.count());}
    } finally {pool.shutdownNow();}
  }

  @Test void legacyPathsAndHttpImageContentTypeRemainReadable() throws Exception {
    String logical="shared/legacy/growth-club-workbuddy/old.png";
    Files.createDirectories(root.resolve(logical).getParent()); Files.writeString(root.resolve(logical),"legacy");
    jdbc.update("INSERT INTO gcw_files(owner_user_id,kind,storage_path,access_key,visibility,content_type) VALUES('legacy','image',?,'old-key','public','image/png')",logical);
    var row=files.findByAccessKey("old-key");
    assertEquals(logical,row.get("storagePath"));
    MockMvc mvc=MockMvcBuilders.standaloneSetup(new FileController(storage,files)).build();
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("legacy","member","member","Legacy"),null,List.of()));
    try{mvc.perform(get("/files/public/old-key")).andExpect(status().isOk()).andExpect(content().contentType("image/png")).andExpect(content().string("legacy"));}
    finally{SecurityContextHolder.clearContext();}
    Files.delete(root.resolve(logical));
    assertEquals(404,assertThrows(ApiException.class,()->storage.load(row)).getStatus());
  }

  @Test void repairsMissingAndSameSizeCorruptEntities() throws Exception {
    var a=storage.store("alice",image("one.png","valid"),"public");
    Path entity=physical(a); Files.writeString(entity,"wrong");
    storage.store("bob",image("two.png","valid"),"public");
    assertEquals("valid",Files.readString(entity));
    Files.delete(entity);
    assertEquals(404,assertThrows(ApiException.class,()->storage.load(files.findByAccessKey((String)a.get("key")))).getStatus());
    storage.store("bob",image("three.png","valid"),"public");
    assertEquals("valid",Files.readString(entity)); assertEquals(1,count("gcw_file_blobs"));
  }

  @Test void databaseFailuresDoNotDeleteExistingEntityAndRetryReusesOrphan() throws Exception {
    var a=storage.store("alice",image("one.png","shared"),"public");
    FileMapper failing=mock(FileMapper.class);
    when(failing.insert(anyMap())).thenThrow(new IllegalStateException("test insert failure"));
    var broken=storage(root,failing);
    assertThrows(IllegalStateException.class,()->broken.store("bob",image("b.png","shared"),"public"));
    assertEquals("shared",Files.readString(physical(a))); assertEquals(1,count("gcw_files"));
    assertThrows(IllegalStateException.class,()->broken.store("bob",image("c.png","orphan"),"public"));
    assertEquals(1,count("gcw_file_blobs"));
    var recovered=storage.store("bob",image("d.png","orphan"),"public");
    assertEquals("orphan",Files.readString(physical(recovered))); assertEquals(2,count("gcw_file_blobs"));
    assertThrows(UnsupportedOperationException.class,()->storage.delete((String)a.get("path")));
    assertTrue(Files.exists(physical(a)));
  }

  @Test void diskFailureRollsBackAndCleansStaging() throws Exception {
    Path blocked=Files.createTempDirectory(root,"blocked-"); Files.writeString(blocked.resolve("blobs"),"not a directory");
    var broken=storage(blocked,files);
    assertThrows(IllegalStateException.class,()->broken.store("bob",image("fail.png","disk"),"public"));
    assertEquals(0,count("gcw_files")); assertEquals(0,count("gcw_file_blobs"));
    try(var staged=Files.list(blocked.resolve(".staging"))){assertEquals(0,staged.count());}
  }

  @Test void rejectsEmptyOversizedAndUnsupportedFiles() {
    assertThrows(ApiException.class,()->storage.store("a",image("empty.png",""),"public"));
    assertThrows(ApiException.class,()->storage.store("a",new MockMultipartFile("file","a.txt","text/plain",new byte[]{1}),"public"));
    assertThrows(ApiException.class,()->storage.store("a",new MockMultipartFile("file","a.png","image/png",new byte[2097153]),"public"));
    assertEquals(0,count("gcw_files"));
  }

  @Test void videoUploadsUseSameDeduplicationWithoutChangingMetadata() {
    byte[] content={0,0,0,20,102,116,121,112};
    var a=storage.store("alice",new MockMultipartFile("file","a.mp4","video/mp4",content),"private");
    var b=storage.store("bob",new MockMultipartFile("file","b.mp4","video/mp4",content),"public");
    assertEquals("video",a.get("kind")); assertEquals("video/mp4",b.get("contentType"));
    assertEquals(1,count("gcw_file_blobs")); assertEquals(2,count("gcw_files"));
    assertEquals("private",files.findByAccessKey((String)a.get("key")).get("visibility"));
    assertEquals("public",files.findByAccessKey((String)b.get("key")).get("visibility"));
  }

  @Test @SuppressWarnings("unchecked") void fileBackupRestoresAndOldBackupPreservesFiles() throws Exception {
    var upload=storage.store("alice",image("backup.png","backup-content"),"public");
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("test-admin","admin","admin","Test"),null,List.of()));
    try {
      var service=new AdminService(mock(MemberMapper.class),mock(IdentityMapper.class),mock(AdminMapper.class),
          mock(MemberService.class),mock(NotificationService.class),mock(AuditService.class),
          new JsonSupport(new ObjectMapper()),jdbc,props(root));
      Map<String,Object> backup=service.exportBackup();
      assertEquals("2.10",backup.get("schemaVersion"));
      assertTrue(((Map<?,?>)backup.get("tables")).containsKey("gcw_user_prefs"));
      new TransactionTemplate(manager).executeWithoutResult(status->service.restoreBackup(backup));
      assertEquals(1,count("gcw_file_blobs")); assertEquals(1,count("gcw_files"));
      assertEquals("backup-content",Files.readString(physical(upload)));
      var oldTables=new LinkedHashMap<>((Map<String,Object>)backup.get("tables"));
      oldTables.remove("gcw_files"); oldTables.remove("gcw_file_blobs"); oldTables.remove("gcw_user_prefs");
      oldTables.remove("gcw_media_assets"); oldTables.remove("gcw_media_uploads"); oldTables.remove("gcw_media_parts");
      oldTables.remove("gcw_media_variants");oldTables.remove("gcw_appearance_themes");oldTables.remove("gcw_appearance_images");
      oldTables.keySet().removeIf(name -> name.startsWith("gcw_qa_"));
      oldTables.keySet().removeIf(name -> name.startsWith("gcw_public_"));
      oldTables.keySet().removeIf(name -> name.startsWith("gcw_vod_") || name.equals("gcw_video_imports") || name.equals("gcw_media_deletions"));
      for(String table:List.of("gcw_public_content_images","gcw_public_images","gcw_public_contents"))jdbc.update("DELETE FROM "+table);
      for(String t:List.of("gcw_badge_themes","gcw_badge_theme_images","gcw_badge_theme_slots","gcw_badge_theme_imports"))oldTables.remove(t);
      new TransactionTemplate(manager).executeWithoutResult(status->service.restoreBackup(Map.of("schemaVersion","2.0","tables",oldTables)));
      assertEquals(1,count("gcw_file_blobs")); assertEquals(1,count("gcw_files"));
      assertEquals("backup-content",Files.readString(physical(upload)));
    } finally {SecurityContextHolder.clearContext();}
  }
}
