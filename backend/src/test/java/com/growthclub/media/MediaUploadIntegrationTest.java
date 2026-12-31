package com.growthclub.media;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.*;
import com.growthclub.config.AppProperties;
import com.growthclub.mapper.*;
import com.growthclub.security.*;
import com.growthclub.service.MemberService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@EnabledIfEnvironmentVariable(named="GCW_MEDIA_TEST_DB_URL",matches=".+")
class MediaUploadIntegrationTest {
  static JdbcTemplate jdbc;static DataSourceTransactionManager manager;static FileMapper files;static Path root;
  MediaProperties props;StorageLocations locations;DatabaseMutex mutex;SharedBlobStore blobs;MediaUploads uploads;MediaJobs jobs;MediaProbe probe;
  @BeforeAll static void database()throws Exception{
    String url=System.getenv("GCW_MEDIA_TEST_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_file_test_media_"))throw new IllegalArgumentException("Isolated local media database required");
    var data=new DriverManagerDataSource(url,"gcw_test","gcw_test_only");jdbc=new JdbcTemplate(data);
    Flyway.configure().dataSource(data).target("7").load().migrate();
    int courses=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_courses",Integer.class);
    Flyway.configure().dataSource(data).load().migrate();assertEquals(courses,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_courses",Integer.class));
    manager=new DataSourceTransactionManager(data);
    var config=new org.apache.ibatis.session.Configuration();config.addMapper(FileMapper.class);
    var factory=new SqlSessionFactoryBean();factory.setDataSource(data);factory.setConfiguration(config);
    files=new SqlSessionTemplate(factory.getObject()).getMapper(FileMapper.class);
    root=Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")),"media-tests-");
  }
  @BeforeEach void setup()throws Exception{
    clean();props=new MediaProperties();props.setEnabled(true);props.setChunkBytes(8);props.setMinFreeBytes(0);props.setMinFreeRatio(0);
    var location=new MediaProperties.Location();Path disk=Files.createTempDirectory(root,"disk-");Files.writeString(disk.resolve(".volume-id"),"test-volume");location.setRoot(disk.toString());location.setVolumeId("test-volume");location.setRequireSeparateFilesystem(false);
    props.getLocations().put("local-media",location);
    var legacy=Files.createTempDirectory(root,"legacy-");
    locations=new StorageLocations(new AppProperties(null,null,null,new AppProperties.Storage("local",legacy.toString(),"",2097152,104857600),null),props);
    mutex=new DatabaseMutex(Objects.requireNonNull(manager.getDataSource()));blobs=new SharedBlobStore(jdbc,mutex,locations,manager);uploads=new MediaUploads(jdbc,props,locations,mutex,manager);
    probe=mock(MediaProbe.class);when(probe.inspect(any(),any())).thenReturn(new MediaProbe.Info(30,1280,720,"h264","aac"));
    jobs=new MediaJobs(jdbc,props,uploads,locations,mutex,blobs,files,probe,manager);
  }
  static void clean(){
    jdbc.update("DELETE FROM gcw_media_deletions");jdbc.update("UPDATE gcw_courses SET deleted_at=NULL,deleted_by=NULL");
    jdbc.update("UPDATE gcw_courses SET media_asset_id=NULL,source_type='EXTERNAL'");
    for(String table:List.of("gcw_media_grants","gcw_media_writes","gcw_media_parts","gcw_media_uploads","gcw_media_variants","gcw_media_assets","gcw_files","gcw_file_blobs"))jdbc.update("DELETE FROM "+table);
    jdbc.update("UPDATE gcw_media_control SET paused=0 WHERE id=1");
  }
  @AfterAll static void after(){clean();}
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  String create(String owner,byte[] bytes){return Maps.text(uploads.create(owner,Maps.map("name","test.mp4","size",bytes.length,"sha256",hash(bytes),"requestKey",UUID.randomUUID().toString())).get("id"));}
  String hash(byte[] bytes){return MediaDigests.hex(MediaDigests.sha256().digest(bytes));}
  void part(String owner,String id,int index,byte[] bytes){uploads.put(owner,id,index,bytes.length,hash(bytes),new ByteArrayInputStream(bytes));}
  String ready(String owner,byte[] bytes){String id=create(owner,bytes);for(int i=0;i<(bytes.length+7)/8;i++)part(owner,id,i,Arrays.copyOfRange(bytes,i*8,Math.min(bytes.length,(i+1)*8)));uploads.complete(owner,id);jobs.processNext();assertEquals("READY",uploads.get(owner,id).get("state"));return Maps.text(uploads.get(owner,id).get("assetId"));}
  int count(String table){return jdbc.queryForObject("SELECT COUNT(*) FROM "+table,Integer.class);}
  ContentDeletionService deletion(){
    var actor=new AuthPrincipal("1","admin","admin","Admin");SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(actor,null,List.of()));
    var p=new com.growthclub.vod.VodProperties(false,"test","cn-shanghai","app-1000000","","","123","aacb547346d615b26f9f9aecaba4e4e0","oss",600,"","",1000000,7,false);
    return new ContentDeletionService(jdbc,uploads,mutex,locations,p,new com.growthclub.vod.VodEnvironment(jdbc,p),mock(com.growthclub.vod.VodCloud.class),mock(MemberService.class),mock(com.growthclub.service.AuditService.class),manager);
  }
  long course(String a){jdbc.update("INSERT INTO gcw_courses(year,month,title,source_type,media_asset_id,published) VALUES(2026,12,'Local deletion','UPLOAD',?,1)",a);return jdbc.queryForObject("SELECT MAX(id) FROM gcw_courses",Long.class);}
  void deleteCourse(ContentDeletionService service,long c){var p=service.preview("course",String.valueOf(c));service.delete("course",String.valueOf(c),Maps.text(p.get("version")));}
  Path assetPath(String a){var b=jdbc.queryForMap("SELECT b.storage_path,b.storage_location_id FROM gcw_media_assets a JOIN gcw_files f ON f.id=a.file_id JOIN gcw_file_blobs b ON b.id=f.blob_id WHERE a.id=?",a);return locations.local(Maps.text(b.get("storage_location_id"))).resolve(Maps.text(b.get("storage_path")));}
  @Test void deletingLastLocalCourseCleansFileButSharedBlobSurvivesOtherAsset(){
    String a=ready("admin:1","same-video".getBytes()),b=ready("admin:1","same-video".getBytes());Path file=assetPath(a);long ca=course(a),cb=course(b);
    try(var d=deletion()){deleteCourse(d,ca);d.runOnce();assertTrue(Files.exists(file));assertEquals("DELETED",jdbc.queryForObject("SELECT status FROM gcw_media_assets WHERE id=?",String.class,a));deleteCourse(d,cb);d.runOnce();assertFalse(Files.exists(file));}
  }
  @Test void localVideoUsedByAnotherCourseIsPreserved(){
    String a=ready("admin:1","shared-course-video".getBytes());long ca=course(a);course(a);
    try(var d=deletion()){deleteCourse(d,ca);d.runOnce();assertTrue(Files.exists(assetPath(a)));assertEquals(0,count("gcw_media_deletions"));}
  }
  @Test void detachedLocalResourceCanBeDeletedButOtherOwnersCannotBeTargeted(){
    String a=ready("admin:1","detached-video".getBytes()),other=ready("admin:other","other-owner-video".getBytes());Path file=assetPath(a);
    try(var d=deletion()){
      assertThrows(ApiException.class,()->d.preview("localAsset",other));
      long c=course(a);assertEquals(false,d.preview("localAsset",a).get("canDelete"));
      jdbc.update("UPDATE gcw_courses SET source_type='NONE',media_asset_id=NULL WHERE id=?",c);
      var p=d.preview("localAsset",a);assertEquals("UPLOAD",p.get("sourceType"));assertEquals(true,p.get("canDelete"));
      d.delete("localAsset",a,Maps.text(p.get("version")));d.runOnce();assertFalse(Files.exists(file));
      assertEquals("CANCELLED",jdbc.queryForObject("SELECT state FROM gcw_media_uploads WHERE asset_id=?",String.class,a));
      assertEquals("DELETED",jdbc.queryForObject("SELECT status FROM gcw_media_assets WHERE id=?",String.class,a));
    }
  }
  @Test void qaReplayDraftIsAReferenceAndKeepsTheVideo(){
    String a=ready("admin:1","qa-shared-video".getBytes());long c=course(a);
    int issue=jdbc.queryForObject("SELECT COALESCE(MAX(issue),0)+1 FROM gcw_qa_rounds WHERE year=2091",Integer.class);
    jdbc.update("INSERT INTO gcw_qa_rounds(year,issue,title,opens_at,closes_at,created_by) VALUES(2091,?,'Deletion fixture',NOW(),NOW()+INTERVAL 1 HOUR,'fixture')",issue);
    long round=jdbc.queryForObject("SELECT id FROM gcw_qa_rounds WHERE year=2091 AND issue=?",Long.class,issue);
    try{
      jdbc.update("INSERT INTO gcw_qa_materials(round_id,kind,payload,state,created_by) VALUES(?,'replay',JSON_OBJECT('sourceType','UPLOAD','mediaAssetId',?),'draft','fixture')",round,a);
      try(var d=deletion()){
        var p=d.preview("course",String.valueOf(c));assertEquals("KEEP_VIDEO",p.get("outcome"));assertEquals(1L,p.get("otherReferences"));
        deleteCourse(d,c);d.runOnce();assertTrue(Files.exists(assetPath(a)));assertEquals(0,count("gcw_media_deletions"));
      }
    }finally{jdbc.update("DELETE FROM gcw_qa_materials WHERE round_id=?",round);jdbc.update("DELETE FROM gcw_qa_rounds WHERE id=?",round);}
  }
  @Test void otherFileReferenceKeepsSharedBlobAndDeletedFileKeyIsRevoked(){
    String a=ready("admin:1","other-file-ref".getBytes());Path file=assetPath(a);long c=course(a);
    long fid=jdbc.queryForObject("SELECT file_id FROM gcw_media_assets WHERE id=?",Long.class,a);
    String oldKey=jdbc.queryForObject("SELECT access_key FROM gcw_files WHERE id=?",String.class,fid);
    jdbc.update("INSERT INTO gcw_files(owner_user_id,kind,original_name,content_type,size_bytes,storage_path,access_key,visibility,blob_id) SELECT owner_user_id,kind,original_name,content_type,size_bytes,storage_path,UUID(),visibility,blob_id FROM gcw_files WHERE id=?",fid);
    try(var d=deletion()){deleteCourse(d,c);d.runOnce();assertTrue(Files.exists(file));assertNull(files.findByAccessKey(oldKey));assertEquals("DELETED",jdbc.queryForObject("SELECT status FROM gcw_media_assets WHERE id=?",String.class,a));}
  }
  @Test void wrongVolumePausesFileDeletionAndRetryFinishesAfterStorageReturns()throws Exception{
    String a=ready("admin:1","volume-protection".getBytes());Path file=assetPath(a);long c=course(a);
    try(var d=deletion()){
      deleteCourse(d,c);Files.writeString(locations.local("local-media").root().resolve(".volume-id"),"wrong-volume");
      d.runOnce();assertTrue(Files.exists(file));assertEquals("RETRY",jdbc.queryForObject("SELECT state FROM gcw_media_deletions",String.class));
      Files.writeString(locations.local("local-media").root().resolve(".volume-id"),"test-volume");
      d.retry(jdbc.queryForObject("SELECT id FROM gcw_media_deletions",String.class));d.runOnce();assertFalse(Files.exists(file));
      assertEquals("DONE",jdbc.queryForObject("SELECT state FROM gcw_media_deletions",String.class));
    }
  }
  @Test void longResourceNamesHaveIndependentLocks(){
    String prefix="long-resource:"+"x".repeat(55);
    try(var first=mutex.acquire(prefix+"a",0);var second=mutex.acquire(prefix+"b",0)){
      first.check();second.check();
      assertEquals("media_busy",assertThrows(ApiException.class,()->mutex.acquire(prefix+"a",0)).getErrorCode());
    }
  }
  @Test void resumeUsesPersistedPartsAndDoesNotExtendExpiryOnReadOrDuplicate(){
    byte[] bytes="first---second--last".getBytes();String id=create("admin:a",bytes);
    part("admin:a",id,0,Arrays.copyOfRange(bytes,0,8));Object expiry=uploads.get("admin:a",id).get("expiresAt");
    long remaining=java.time.Duration.between(java.time.Instant.now(),java.time.Instant.parse(String.valueOf(expiry))).toSeconds();
    assertTrue(remaining>props.getExpirySeconds()-10 && remaining<=props.getExpirySeconds());
    uploads=new MediaUploads(jdbc,props,locations,mutex,manager);
    part("admin:a",id,0,Arrays.copyOfRange(bytes,0,8));assertEquals(expiry,uploads.get("admin:a",id).get("expiresAt"));
    assertEquals(1,((List<?>)uploads.get("admin:a",id).get("parts")).size());
    assertThrows(ApiException.class,()->uploads.get("admin:b",id));
    assertThrows(ApiException.class,()->part("admin:b",id,1,Arrays.copyOfRange(bytes,8,16)));
    assertThrows(ApiException.class,()->part("admin:a",id,0,"conflict".getBytes()));
    assertThrows(ApiException.class,()->uploads.complete("admin:a",id));
    for(int i=1;i<3;i++)part("admin:a",id,i,Arrays.copyOfRange(bytes,i*8,Math.min(bytes.length,(i+1)*8)));
    uploads.complete("admin:a",id);jobs.processNext();var done=uploads.get("admin:a",id);assertEquals("READY",done.get("state"));
    assertEquals(done,uploads.complete("admin:a",id));assertEquals(1,count("gcw_media_assets"));
  }
  @Test void globalDedupKeepsOwnersKeysAndOriginalStorageLocation()throws Exception{
    byte[] bytes="same-content-with-new-name".getBytes();String a=ready("admin:a",bytes);String b=ready("admin:b",bytes);
    assertNotEquals(a,b);assertEquals(1,count("gcw_file_blobs"));assertEquals(2,count("gcw_files"));
    assertEquals(2,jdbc.queryForObject("SELECT COUNT(DISTINCT access_key) FROM gcw_files",Integer.class));
    var row=jdbc.queryForMap("SELECT storage_location_id,storage_path FROM gcw_file_blobs");
    Path target=locations.local("local-media").resolve(Maps.text(row.get("storage_path")));assertArrayEquals(bytes,Files.readAllBytes(target));
    props.setDefaultLocation("other");props.getLocations().put("other",props.getLocations().get("local-media"));
    assertEquals("local-media",row.get("storage_location_id"));
    props.setDefaultLocation("local-media");
    Files.writeString(target,"corrupt");ready("admin:c",bytes);assertArrayEquals(bytes,Files.readAllBytes(target));
  }
  @Test void twoPartsCanUploadConcurrentlyAndFailedWriteCanRetry()throws Exception{
    byte[] bytes="12345678abcdefgh".getBytes();String id=create("a",bytes);
    try(var pool=Executors.newFixedThreadPool(2)){
      var a=pool.submit(()->part("a",id,0,Arrays.copyOfRange(bytes,0,8)));var b=pool.submit(()->part("a",id,1,Arrays.copyOfRange(bytes,8,16)));a.get(10,TimeUnit.SECONDS);b.get(10,TimeUnit.SECONDS);
    }assertEquals(2,count("gcw_media_parts"));
    String retry=create("b",bytes);
    assertThrows(ApiException.class,()->uploads.put("b",retry,0,8,hash(Arrays.copyOfRange(bytes,0,8)),new InputStream(){public int read()throws IOException{throw new IOException("injected disk/network failure");}}));
    assertEquals(0,count("gcw_media_writes"));part("b",retry,0,Arrays.copyOfRange(bytes,0,8));
  }
  @Test void activeWritesBlockExpiryCleanupAndCancellationCannotPublishAfterClaim()throws Exception{
    byte[] bytes="12345678".getBytes();String id=create("a",bytes);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
    InputStream blocked=new ByteArrayInputStream(bytes){@Override public synchronized int read(byte[] b,int off,int len){entered.countDown();try{release.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){throw new RuntimeException(e);}return super.read(b,off,len);}};
    try(var pool=Executors.newSingleThreadExecutor()){
      var result=pool.submit(()->uploads.put("a",id,0,8,hash(bytes),blocked));assertTrue(entered.await(5,TimeUnit.SECONDS));
      jdbc.update("UPDATE gcw_media_uploads SET expires_at=TIMESTAMPADD(SECOND,-1,NOW(3)) WHERE id=?",id);jobs.cleanupSession(id,true);assertEquals("UPLOADING",uploads.get("a",id).get("state"));
      uploads.cancel("a",id);jobs.cleanupSession(id,true);assertEquals("PENDING",jdbc.queryForObject("SELECT cleanup_state FROM gcw_media_uploads WHERE id=?",String.class,id));
      release.countDown();assertThrows(ExecutionException.class,()->result.get(5,TimeUnit.SECONDS));
    }jobs.cleanupSession(id,true);assertEquals("DONE",jdbc.queryForObject("SELECT cleanup_state FROM gcw_media_uploads WHERE id=?",String.class,id));assertEquals(0,count("gcw_media_parts"));
  }
  @Test void expiredAndTerminalCleanupPreservesBlobsAndUnknownDirectories()throws Exception{
    byte[] bytes="valid".getBytes();ready("a",bytes);String id=create("b",bytes);
    Path unknown=locations.local("local-media").resolve("staging/uploads/unknown/report-only.txt");Files.createDirectories(unknown.getParent());Files.writeString(unknown,"keep");
    jdbc.update("UPDATE gcw_media_uploads SET expires_at=TIMESTAMPADD(SECOND,-1,NOW(3)) WHERE id=?",id);jobs.expire();
    assertEquals("EXPIRED",uploads.get("b",id).get("state"));assertEquals(1,count("gcw_file_blobs"));assertTrue(Files.exists(unknown));
    assertThrows(ApiException.class,()->part("b",id,0,bytes));
  }
  @Test void validatesSizeMountSpaceAndActualServerDigest()throws Exception{
    props.setMaxBytes(4);assertThrows(ApiException.class,()->create("a",new byte[5]));props.setMaxBytes(2147483648L);
    props.setMinFreeBytes(Long.MAX_VALUE);assertEquals(507,assertThrows(ApiException.class,()->create("a",new byte[8])).getStatus());props.setMinFreeBytes(0);
    Path marker=locations.local("local-media").root().resolve(".volume-id");Files.writeString(marker,"wrong-volume");assertEquals(503,assertThrows(ApiException.class,()->create("a",new byte[8])).getStatus());Files.writeString(marker,"test-volume");
    String id=create("a",new byte[8]);assertThrows(ApiException.class,()->uploads.put("a",id,0,8,hash(new byte[8]),new ByteArrayInputStream("different".getBytes())));assertEquals(0,count("gcw_media_parts"));
    part("a",id,0,"mismatch".getBytes());uploads.complete("a",id);jobs.processNext();assertEquals("FAILED",uploads.get("a",id).get("state"));assertEquals(0,count("gcw_media_assets"));
  }
  @Test void restartsExpiredMergeLeaseAndDatabaseFailureNeverDeletesSharedBytes()throws Exception{
    byte[] bytes="valid".getBytes();String asset=ready("a",bytes);String id=create("b",bytes);part("b",id,0,bytes);uploads.complete("b",id);
    jdbc.update("UPDATE gcw_media_uploads SET state='PROCESSING',lease_token='dead-worker',lease_until=TIMESTAMPADD(SECOND,-1,NOW(3)) WHERE id=?",id);
    Path abandoned=locations.local("local-media").resolve("staging/assembly/"+id+"/dead.part");Files.createDirectories(abandoned.getParent());Files.writeString(abandoned,"partial");jobs.processNext();assertEquals("READY",uploads.get("b",id).get("state"));
    FileMapper broken=mock(FileMapper.class);when(broken.insert(anyMap())).thenThrow(new IllegalStateException("injected database failure"));
    jobs=new MediaJobs(jdbc,props,uploads,locations,mutex,blobs,broken,probe,manager);String failed=create("c",bytes);part("c",failed,0,bytes);uploads.complete("c",failed);jobs.processNext();
    assertEquals("FAILED",uploads.get("c",failed).get("state"));assertEquals(2,count("gcw_media_assets"));assertEquals(1,count("gcw_file_blobs"));
    var blob=jdbc.queryForMap("SELECT storage_path FROM gcw_file_blobs");assertArrayEquals(bytes,Files.readAllBytes(locations.local("local-media").resolve(Maps.text(blob.get("storage_path")))));
  }
  @Test void playbackChecksCurrentPublicationIdentityExpiryAndPublicKeys()throws Exception{
    String asset=ready("admin:1","video".getBytes());var members=mock(MemberService.class);var mapper=mock(MemberMapper.class);var identities=mock(CurrentIdentityResolver.class);
    var courses=new CourseMedia(jdbc,members,mapper,identities,locations,props,uploads);
    var principal=new AuthPrincipal("1","admin","admin","Admin");SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,null,List.of()));when(identities.resolve(any())).thenReturn(principal);
    var descriptor=courses.preview(asset,false);String grant=Maps.text(descriptor.get("url")).substring("/api/media/stream/".length());assertTrue(courses.stream(grant).get("X-Accel-Redirect").startsWith("/_media/local/"));
    long remaining=java.time.Duration.between(java.time.Instant.now(),java.time.Instant.parse(Maps.text(descriptor.get("expiresAt")))).toSeconds();
    assertTrue(remaining>props.getGrantSeconds()-10 && remaining<=props.getGrantSeconds(), "Playback expiry must represent the database TTL in UTC");
    String key=jdbc.queryForObject("SELECT access_key FROM gcw_files LIMIT 1",String.class);
    var controller=new com.growthclub.storage.FileController(null,files);assertEquals(404,assertThrows(ApiException.class,()->controller.publicFile(key)).getStatus());assertEquals(404,assertThrows(ApiException.class,()->controller.file(key)).getStatus());
    when(identities.resolve(any())).thenReturn(null);assertEquals(403,assertThrows(ApiException.class,()->courses.stream(grant)).getStatus());when(identities.resolve(any())).thenReturn(principal);
    jdbc.update("UPDATE gcw_media_grants SET expires_at=TIMESTAMPADD(SECOND,-1,NOW(3))");assertEquals(401,assertThrows(ApiException.class,()->courses.stream(grant)).getStatus());
  }
  @Test void concurrentWorkersCompleteIndependentSessionsWithOneSharedBlob()throws Exception{
    byte[] bytes="same".getBytes();String a=create("admin:a",bytes),b=create("admin:b",bytes);
    part("admin:a",a,0,bytes);part("admin:b",b,0,bytes);uploads.complete("admin:a",a);uploads.complete("admin:b",b);
    var other=new MediaJobs(jdbc,props,uploads,locations,new DatabaseMutex(manager.getDataSource()),blobs,files,probe,manager);
    try(var pool=Executors.newFixedThreadPool(2)){var first=pool.submit(jobs::processNext);var second=pool.submit(other::processNext);first.get(10,TimeUnit.SECONDS);second.get(10,TimeUnit.SECONDS);}
    jobs.processNext();assertEquals(2,count("gcw_media_assets"));assertEquals(1,count("gcw_file_blobs"));
    assertEquals("READY",uploads.get("admin:a",a).get("state"));assertEquals("READY",uploads.get("admin:b",b).get("state"));
  }
  @Test void restoreBlocksCleanupAndInvalidatesSessionsWithoutDeletingFormalMedia(){
    ready("admin:a","saved".getBytes());String id=create("admin:a","pending".getBytes());
    var guard=new MediaRestoreGuard(jdbc,mutex,manager);
    new org.springframework.transaction.support.TransactionTemplate(manager).executeWithoutResult(status->{
      guard.begin();assertEquals(503,assertThrows(ApiException.class,uploads::available).getStatus());
      assertEquals("media_busy",assertThrows(ApiException.class,()->mutex.acquire("media-staging-cleanup",0)).getErrorCode());
      guard.invalidateRestoredSessions();
    });
    uploads.available();assertEquals("INVALIDATED",uploads.get("admin:a",id).get("state"));assertEquals(1,count("gcw_media_assets"));
    jobs.cleanupSession(id,false);assertEquals(1,count("gcw_file_blobs"));
  }
  @Test void memberGrantIsRevokedOnUnpublishAndRenewalDoesNotRecordViews(){
    String asset=ready("admin:1","saved".getBytes());Long course=jdbc.queryForObject("SELECT id FROM gcw_courses LIMIT 1",Long.class);
    jdbc.update("UPDATE gcw_courses SET published=1,source_type='UPLOAD',video_url='',media_asset_id=? WHERE id=?",asset,course);
    var members=mock(MemberService.class);var identities=mock(CurrentIdentityResolver.class);var principal=new AuthPrincipal("member-a","member","member","Member");
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,null,List.of()));when(identities.resolve(any())).thenReturn(principal);
    var media=new CourseMedia(jdbc,members,mock(MemberMapper.class),identities,locations,props,uploads);
    int views=count("gcw_course_view_events");var first=media.playback(course,false);var second=media.playback(course,false);assertNotEquals(first.get("url"),second.get("url"));assertEquals(views,count("gcw_course_view_events"));
    String grant=Maps.text(first.get("url")).substring("/api/media/stream/".length());media.stream(grant);
    jdbc.update("UPDATE gcw_courses SET published=0 WHERE id=?",course);assertEquals(403,assertThrows(ApiException.class,()->media.stream(grant)).getStatus());
  }
  @Test void qaMediaIsScopedAndRevalidatesPublishedSnapshot(){
    String asset=ready("member:qa-operator|qa","qa-video".getBytes());
    var members=mock(MemberService.class);var identities=mock(CurrentIdentityResolver.class);
    var operator=new AuthPrincipal("qa-operator","member","operator","QA operator");
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(operator,null,List.of()));
    jdbc.update("UPDATE gcw_role_permissions SET enabled=1 WHERE role='operator' AND perm_key='manage_questions'");
    var qa=new QaMedia(jdbc,members,props,locations,new ObjectMapper(),uploads);
    var media=new CourseMedia(jdbc,members,mock(MemberMapper.class),identities,locations,props,uploads);
    org.springframework.test.util.ReflectionTestUtils.setField(media,"qaMedia",qa);
    when(identities.resolve(any())).thenReturn(operator);
    var preview=qa.preview(asset);String previewToken=Maps.text(preview.get("url")).substring("/api/media/stream/".length());
    assertTrue(media.stream(previewToken).containsKey("X-Accel-Redirect"));
    var outsider=new AuthPrincipal("different","member","operator","Other");
    when(identities.resolve(any())).thenReturn(outsider);assertThrows(ApiException.class,()->media.stream(previewToken));
    int issue=jdbc.queryForObject("SELECT COALESCE(MAX(issue),0)+1 FROM gcw_qa_rounds WHERE year=2088",Integer.class);
    jdbc.update("INSERT INTO gcw_qa_rounds(year,issue,title,opens_at,closes_at,enabled,created_by) VALUES(2088,?,'media fixture',NOW(),NOW()+INTERVAL 1 HOUR,1,'test')",issue);
    long round=jdbc.queryForObject("SELECT id FROM gcw_qa_rounds WHERE year=2088 AND issue=?",Long.class,issue);
    jdbc.update("INSERT INTO gcw_qa_materials(round_id,kind,payload,state,created_by) VALUES(?,'replay',JSON_OBJECT('sourceType','UPLOAD','mediaAssetId',?),'published','test')",round,asset);
    var viewer=new AuthPrincipal("qa-viewer","member","member","Viewer");
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(viewer,null,List.of()));when(identities.resolve(any())).thenReturn(viewer);
    var playback=qa.playback(round);String token=Maps.text(playback.get("url")).substring("/api/media/stream/".length());
    assertTrue(media.stream(token).containsKey("X-Accel-Redirect"));
    jdbc.update("UPDATE gcw_qa_materials SET state='withdrawn' WHERE round_id=?",round);
    assertThrows(ApiException.class,()->media.stream(token));assertThrows(ApiException.class,()->qa.playback(round));
    jdbc.update("DELETE FROM gcw_media_grants WHERE qa_round_id=?",round);jdbc.update("DELETE FROM gcw_qa_materials WHERE round_id=?",round);jdbc.update("DELETE FROM gcw_qa_rounds WHERE id=?",round);
  }
}
