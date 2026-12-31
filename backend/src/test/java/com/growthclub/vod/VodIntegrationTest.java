package com.growthclub.vod;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.growthclub.common.*;
import com.growthclub.config.AppProperties;
import com.growthclub.media.*;
import com.growthclub.security.AuthPrincipal;
import com.growthclub.service.MemberService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongConsumer;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@EnabledIfEnvironmentVariable(named="GCW_VOD_TEST_DB_URL",matches=".+")
class VodIntegrationTest {
  static JdbcTemplate jdbc;static DataSourceTransactionManager manager;static final ObjectMapper JSON=new ObjectMapper();
  VodProperties props;VodEnvironment environment;VodService service;VodWorker worker;VodCloud cloud;MeetingGateway meeting;MediaDownload download;MemberService member;StorageLocations locations;Path root;
  String cloudState;String cloudId="0123456789abcdef0123456789abcdef";
  VodAvailability availability;
  MediaUploads uploads;MediaJobs mediaJobs;MediaProperties media;MediaProbe probe;
  ContentDeletionService deletions;
  static VodProperties properties(String env){return new VodProperties(true,env,"cn-shanghai","app-1000000","key","secret","123","aacb547346d615b26f9f9aecaba4e4e0","oss",600,"https://example.test/api/vod/callback","ExampleKey123",21474836480L,7,false);}
  @BeforeAll static void database(){
    String url=System.getenv("GCW_VOD_TEST_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_file_test_media_vod"))throw new IllegalArgumentException("An isolated local database is required");
    var data=new DriverManagerDataSource(url,"gcw_test","gcw_test_only");jdbc=new JdbcTemplate(data);manager=new DataSourceTransactionManager(data);Flyway.configure().dataSource(data).load().migrate();
  }
  @BeforeEach void setup()throws Exception{
    jdbc.update("DELETE FROM gcw_media_deletions");jdbc.update("UPDATE gcw_courses SET deleted_at=NULL,deleted_by=NULL");
    jdbc.update("UPDATE gcw_courses SET vod_asset_id=NULL,source_type='EXTERNAL'");
    for(String table:List.of("gcw_vod_events","gcw_vod_parts","gcw_video_imports","gcw_vod_assets","gcw_vod_environment"))jdbc.update("DELETE FROM "+table);
    jdbc.update("DELETE FROM gcw_media_writes");jdbc.update("DELETE FROM gcw_media_parts");jdbc.update("DELETE FROM gcw_media_uploads");
    jdbc.update("UPDATE gcw_media_control SET paused=0 WHERE id=1");
    root=Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")),"vod-test-");Files.writeString(root.resolve(".volume-id"),"vod-tests");
    media=new MediaProperties();media.setEnabled(true);media.setMinFreeBytes(0);media.setMinFreeRatio(0);
    var loc=new MediaProperties.Location();loc.setRoot(root.toString());loc.setVolumeId("vod-tests");loc.setRequireSeparateFilesystem(false);media.getLocations().put("local-media",loc);
    locations=new StorageLocations(new AppProperties(null,null,null,new AppProperties.Storage("local",root.toString(),"",2097152,104857600),null),media);
    var mutex=new DatabaseMutex(manager.getDataSource());uploads=new MediaUploads(jdbc,media,locations,mutex,manager);
    props=properties("test");environment=new VodEnvironment(jdbc,props);environment.initialize();
    member=mock(MemberService.class);meeting=mock(MeetingGateway.class);cloud=mock(VodCloud.class);download=mock(MediaDownload.class);
    when(meeting.files(anyString())).thenReturn(List.of(new MeetingGateway.RecordingFile("file1","测试会议",16,"https://test.myqcloud.com/file.mp4","https://test.myqcloud.com/file.txt")));
    when(download.describe(anyString())).thenReturn(new MediaDownload.Metadata(16,"\"etag\""));
    doAnswer(inv->{Path p=inv.getArgument(1);Files.createDirectories(p.getParent());Files.write(p,new byte[16]);((LongConsumer)inv.getArgument(4)).accept(16);return null;}).when(download).download(anyString(),any(),anyLong(),anyString(),any());
    when(download.text(anyString(),anyInt())).thenReturn("内部逐字稿".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    probe=mock(MediaProbe.class);when(probe.inspect(any(),any())).thenReturn(new MediaProbe.Info(10,960,540,"h264","aac"));
    mediaJobs=new MediaJobs(jdbc,media,uploads,locations,mutex,mock(SharedBlobStore.class),mock(com.growthclub.mapper.FileMapper.class),probe,manager);
    cloudState=null;
    when(cloud.info(any(),any())).thenAnswer(inv->{
      if(cloudState==null)return MissingNode.getInstance();
      var j=jdbc.queryForMap("SELECT reference_id FROM gcw_video_imports LIMIT 1");
      return JSON.valueToTree(Map.of("AppId","app-1000000","CateId",123,"ReferenceId",j.get("reference_id"),"VideoId",cloudId,"Status",cloudState));
    });
    when(cloud.create(anyString(),anyString(),anyLong())).thenAnswer(inv->{cloudState="Uploading";return new VodCloud.Ticket(cloudId,"","","","","","");});
    when(cloud.refresh(anyString())).thenReturn(new VodCloud.Ticket(cloudId,"","","","","",""));
    when(cloud.begin(any())).thenReturn("multipart");when(cloud.parts(any(),anyString())).thenReturn(List.of());
    when(cloud.upload(any(),anyString(),anyInt(),any(),anyLong(),anyLong())).thenAnswer(inv->new VodCloud.Part(inv.getArgument(2),"etag",inv.getArgument(5)));
    doAnswer(inv->{cloudState="Normal";return null;}).when(cloud).complete(any(),anyString(),anyList());
    when(cloud.playback(anyString())).thenReturn(List.of(new VodCloud.Variant("https://vod.example/test.mp4?Signature=abc&Expires=9999999999","mp4","LD",960,540,500),new VodCloud.Variant("https://vod.example/test.m3u8?Signature=abc&Expires=9999999999","m3u8","LD",960,540,500)));
    availability=new VodAvailability(jdbc,props,environment,cloud,download,mutex,manager);
    service=new VodService(jdbc,props,environment,meeting,cloud,download,media,uploads,locations,member,mock(com.growthclub.service.AuditService.class),manager,availability);
    deletions=new ContentDeletionService(jdbc,uploads,mutex,locations,props,environment,cloud,member,mock(com.growthclub.service.AuditService.class),manager);
    org.springframework.test.util.ReflectionTestUtils.setField(service,"deletions",deletions);
    doAnswer(inv->{cloudState=null;return null;}).when(cloud).delete(anyString());
    worker=new VodWorker(jdbc,props,environment,service,meeting,cloud,download,locations,uploads,probe,mutex,manager);
    login();
  }
  static void login(){var actor=new AuthPrincipal("1","admin","admin","Admin");SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(actor,null,List.of()));}
  @AfterEach void close(){worker.close();availability.close();deletions.close();SecurityContextHolder.clearContext();}
  void cleanVideos(){for(int n=0;n<3;n++){jdbc.update("UPDATE gcw_media_deletions SET next_attempt_at=NOW(3)");deletions.runOnce();}}
  Map<String,Object> delete(String kind,String id){return deletions.delete(kind,id,Maps.text(deletions.preview(kind,id).get("version")));}
  String create(){return Maps.text(service.create("meeting1","file1").get("id"));}
  void step(){jdbc.update("UPDATE gcw_video_imports SET next_attempt_at=NOW(3)");worker.runOnce();}
  String ready(){String id=create();for(int i=0;i<4;i++)step();assertEquals("READY",service.task(id).get("state"));return id;}
  String asset(String id){return Maps.text(service.task(id).get("assetId"));}
  static String hash(byte[] bytes){try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));}catch(Exception e){throw new IllegalStateException(e);}}
  Map<String,Object> local(){return service.createLocal(Maps.map("name","本地课程.mp4","size",16,"sha256",hash(new byte[16]),"requestKey","local-upload-request-123"));}
  Map<String,Object> received(){var u=local();service.localPart(Maps.text(u.get("id")),0,16,hash(new byte[16]),new java.io.ByteArrayInputStream(new byte[16]));return u;}
  String localReady(){var u=received();String id=Maps.text(u.get("importId"));service.completeLocal(Maps.text(u.get("id")));mediaJobs.processNext();step();step();assertEquals("READY",service.task(id).get("state"));return id;}
  long course(String asset,String name){jdbc.update("INSERT INTO gcw_courses(year,month,title,source_type,vod_asset_id,published) VALUES(2026,12,?,'VOD',?,1)",name,asset);return jdbc.queryForObject("SELECT MAX(id) FROM gcw_courses",Long.class);}
  @Test void deletingTaskPreservesReferencedVideoAndPlayback(){
    String id=ready(),a=asset(id);course(a,"Keep video");clearInvocations(cloud);delete("task",id);
    assertEquals(0,((List<?>)service.tasks(1).get("items")).size());assertThrows(ApiException.class,()->service.task(id));
    assertEquals("READY",assetState(a));assertNotNull(service.playback(a,false,false,false));verify(cloud,never()).delete(anyString());
    assertEquals(1,((List<?>)service.assets(1,true).get("items")).size());assertEquals("内部逐字稿",service.transcript(a));
    assertThrows(ApiException.class,()->service.retryTranscript(id));
  }
  @Test void legacyDeletedVideoTaskCanBeHiddenWithoutRepeatingCloudOrDiskCleanup()throws Exception{
    String id=ready(),a=asset(id);Path original=root.resolve("staging/vod/test/"+id+".mp4");
    jdbc.update("UPDATE gcw_vod_assets SET state='DELETED' WHERE id=?",a);
    jdbc.update("UPDATE gcw_video_imports SET state='CANCELLED',cleaned_at=NOW(3) WHERE id=?",id);
    clearInvocations(cloud);
    var preview=deletions.preview("task",id);
    assertEquals(false,preview.get("deleted"));assertEquals(true,preview.get("canDelete"));assertEquals("REMOVE_TASK",preview.get("outcome"));
    assertEquals(1,((List<?>)service.tasks(1).get("items")).size());
    assertEquals("delete_preview_changed",assertThrows(ApiException.class,()->deletions.delete("task",id,"stale-preview")).getErrorCode());
    assertNull(jdbc.queryForObject("SELECT hidden_at FROM gcw_video_imports WHERE id=?",java.sql.Timestamp.class,id));
    var removed=deletions.delete("task",id,Maps.text(preview.get("version")));
    assertEquals("NONE",removed.get("cleanupState"));assertEquals("REMOVE_TASK",removed.get("outcome"));
    assertEquals(0,((List<?>)service.tasks(1).get("items")).size());assertEquals(0L,service.tasks(1).get("total"));
    assertThrows(ApiException.class,()->service.task(id));assertEquals("DELETED",assetState(a));
    assertEquals("内部逐字稿",service.transcript(a));assertTrue(Files.exists(original));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_deletions",Integer.class));
    assertEquals(true,deletions.preview("task",id).get("deleted"));
    assertEquals("UNCHANGED",deletions.delete("task",id,Maps.text(preview.get("version"))).get("cleanupState"));
    verifyNoInteractions(cloud);
  }
  @Test void visibleTaskForCompletedDeletionCanBeHiddenWithoutChangingCleanupHistory(){
    String id=ready(),a=asset(id);delete("task",id);cleanVideos();
    jdbc.update("UPDATE gcw_video_imports SET hidden_at=NULL WHERE id=?",id);
    var cleanup=jdbc.queryForMap("SELECT * FROM gcw_media_deletions WHERE resource_id=?",a);clearInvocations(cloud);
    var preview=deletions.preview("task",id);assertEquals(false,preview.get("deleted"));
    assertEquals("REMOVE_TASK",preview.get("outcome"));delete("task",id);
    assertEquals(0,((List<?>)service.tasks(1).get("items")).size());
    assertEquals(cleanup,jdbc.queryForMap("SELECT * FROM gcw_media_deletions WHERE resource_id=?",a));
    assertEquals("内部逐字稿",service.transcript(a));verifyNoInteractions(cloud);
  }
  @Test void legacyTaskRemovalRollsBackWhenTransactionFails(){
    String id=ready(),a=asset(id);jdbc.update("UPDATE gcw_vod_assets SET state='DELETED' WHERE id=?",a);
    var audit=(com.growthclub.service.AuditService)org.springframework.test.util.ReflectionTestUtils.getField(deletions,"audit");
    doThrow(new RuntimeException("audit failure")).when(audit).log(anyString(),anyString(),anyString(),anyString(),anyString(),any());
    assertThrows(RuntimeException.class,()->delete("task",id));
    assertNull(jdbc.queryForObject("SELECT hidden_at FROM gcw_video_imports WHERE id=?",java.sql.Timestamp.class,id));
    assertEquals("DELETED",assetState(a));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_deletions",Integer.class));
  }
  @Test void lastCourseDeletionCleansVideoAndHiddenTaskButPreservesTxt()throws Exception{
    String id=ready(),a=asset(id);long first=course(a,"First"),second=course(a,"Second");
    assertEquals("KEEP_VIDEO",delete("course",String.valueOf(first)).get("outcome"));assertEquals("READY",assetState(a));
    delete("task",id);assertEquals("DELETE_VIDEO",delete("course",String.valueOf(second)).get("outcome"));assertEquals("DELETING",assetState(a));
    assertThrows(ApiException.class,()->service.validateCourse(a));assertThrows(ApiException.class,()->service.playback(a,false,false,false));cleanVideos();
    assertEquals("DELETED",assetState(a));assertEquals("内部逐字稿",service.transcript(a));assertFalse(Files.exists(root.resolve("staging/vod/test/"+id+".mp4")));
    assertEquals(0,((List<?>)service.tasks(1).get("items")).size());assertEquals(0,((List<?>)service.assets(1,false).get("items")).size());
    assertTrue(deletions.cleanupList().stream().anyMatch(row->a.equals(row.get("resourceId"))&&"READY".equals(row.get("transcriptState"))));
  }
  @Test void deletingUnreferencedTaskRevokesWritesAndCleansEveryImportStage(){
    for(String state:List.of("QUEUED","DOWNLOADING","UPLOADING","TRANSCODING","PAUSED","FAILED","CANCELLED","READY")){
      jdbc.update("UPDATE gcw_vod_assets SET state='DELETED'");cloudState=null;String id=create();jdbc.update("UPDATE gcw_video_imports SET state=? WHERE id=?",state,id);
      String a=asset(id);delete("task",id);assertEquals("DELETING",assetState(a));assertThrows(ApiException.class,()->service.action(id,"resume",0));cleanVideos();assertEquals("DELETED",assetState(a));
    }
  }
  @Test void localWaitingAndAssemblingTasksCanBeDeletedWithoutMeetingOrCloudCreate(){
    for(boolean assembling:List.of(false,true)){
      var u=received();String id=Maps.text(u.get("importId")),a=asset(id);if(assembling)service.completeLocal(Maps.text(u.get("id")));
      delete("task",id);assertThrows(ApiException.class,()->service.localPart(Maps.text(u.get("id")),0,16,hash(new byte[16]),new java.io.ByteArrayInputStream(new byte[16])));cleanVideos();assertEquals("DELETED",assetState(a));
      jdbc.update("DELETE FROM gcw_media_deletions");jdbc.update("UPDATE gcw_media_uploads SET request_key=UUID() WHERE id=?",u.get("id"));
    }
    verifyNoInteractions(meeting);verify(cloud,never()).create(anyString(),anyString(),anyLong());
  }
  @Test void changedReferencesRequireNewConfirmationAndAssetDeletionRejectsSharing(){
    String id=ready(),a=asset(id);var p=deletions.preview("task",id);course(a,"Concurrent association");
    assertEquals("delete_preview_changed",assertThrows(ApiException.class,()->deletions.delete("task",id,Maps.text(p.get("version")))).getErrorCode());
    assertEquals(false,deletions.preview("asset",a).get("canDelete"));assertThrows(ApiException.class,()->delete("asset",a));assertEquals("READY",assetState(a));
  }
  @Test void concurrentAssociationCommitsBeforeDeletionRechecksPreview()throws Exception{
    String id=ready(),a=asset(id);var p=deletions.preview("task",id);
    var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
    try(var pool=Executors.newFixedThreadPool(2)){
      var associate=pool.submit(()->new org.springframework.transaction.support.TransactionTemplate(manager).executeWithoutResult(status->{
        uploads.lockControl();service.validateCourse(a);entered.countDown();
        try{assertTrue(release.await(5,TimeUnit.SECONDS));}catch(InterruptedException e){throw new RuntimeException(e);}
        course(a,"Concurrent committed course");
      }));
      assertTrue(entered.await(5,TimeUnit.SECONDS));
      var remove=pool.submit(()->{login();try{return assertThrows(ApiException.class,()->deletions.delete("task",id,Maps.text(p.get("version")))).getErrorCode();}finally{SecurityContextHolder.clearContext();}});
      release.countDown();associate.get(10,TimeUnit.SECONDS);
      assertEquals("delete_preview_changed",remove.get(10,TimeUnit.SECONDS));assertEquals("READY",assetState(a));
      assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_deletions",Integer.class));
    }finally{release.countDown();}
  }
  @Test void deletionWaitsForInFlightCloudCreationAndCleansTheLateVideo()throws Exception{
    String id=create(),a=asset(id);step();step();
    var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
    doAnswer(inv->{
      entered.countDown();assertTrue(release.await(10,TimeUnit.SECONDS));cloudState="Uploading";return new VodCloud.Ticket(cloudId,"","","","","","");
    }).when(cloud).create(anyString(),anyString(),anyLong());
    try(var pool=Executors.newSingleThreadExecutor()){
      var importing=pool.submit(this::step);assertTrue(entered.await(5,TimeUnit.SECONDS));
      var p=deletions.preview("task",id);deletions.delete("task",id,Maps.text(p.get("version")));
      assertDoesNotThrow(()->deletions.delete("task",id,Maps.text(p.get("version"))));
      deletions.runOnce();assertEquals("PENDING",jdbc.queryForObject("SELECT state FROM gcw_media_deletions",String.class));
      verify(cloud,never()).delete(anyString());release.countDown();importing.get(10,TimeUnit.SECONDS);
      cleanVideos();assertEquals("DELETED",assetState(a));verify(cloud).delete(cloudId);
    }finally{release.countDown();}
  }
  @Test void cleanupRestartKeepsCloudConfirmationAndDoesNotDeleteAgain()throws Exception{
    String id=ready(),a=asset(id);delete("task",id);deletions.runOnce();
    Files.writeString(root.resolve(".volume-id"),"wrong-volume");cleanVideos();
    assertEquals(1,jdbc.queryForObject("SELECT cloud_deleted FROM gcw_media_deletions",Integer.class));
    clearInvocations(cloud);Files.writeString(root.resolve(".volume-id"),"vod-tests");deletions.close();
    deletions=new ContentDeletionService(jdbc,uploads,new DatabaseMutex(manager.getDataSource()),locations,props,environment,cloud,member,mock(com.growthclub.service.AuditService.class),manager);
    cleanVideos();assertEquals("DELETED",assetState(a));verifyNoInteractions(cloud);
  }
  @Test void restoredCleanupCannotTargetReadyOrOtherEnvironmentResources(){
    String id=ready(),a=asset(id);delete("task",id);
    jdbc.update("UPDATE gcw_vod_assets SET state='READY' WHERE id=?",a);assertThrows(ApiException.class,deletions::validateRestored);
    assertThrows(ApiException.class,()->deletions.retry(jdbc.queryForObject("SELECT id FROM gcw_media_deletions",String.class)));
    jdbc.update("UPDATE gcw_vod_assets SET state='DELETING' WHERE id=?",a);jdbc.update("UPDATE gcw_media_deletions SET environment='prod'");
    assertThrows(ApiException.class,deletions::validateRestored);clearInvocations(cloud);cleanVideos();verifyNoInteractions(cloud);
  }
  @Test void cloudFailureIsDurableRetryableAndNeverLeakesProviderMessage(){
    String id=ready(),a=asset(id);doThrow(new RuntimeException("secret signed URL")).when(cloud).delete(anyString());delete("task",id);cleanVideos();
    var d=jdbc.queryForMap("SELECT * FROM gcw_media_deletions");assertEquals("RETRY",d.get("state"));assertFalse(Maps.text(d.get("error_message")).contains("secret"));assertEquals("DELETING",assetState(a));
    doAnswer(inv->{cloudState=null;return null;}).when(cloud).delete(anyString());deletions.retry(Maps.text(d.get("id")));cleanVideos();assertEquals("DELETED",assetState(a));
  }
  @Test void transactionFailureRollsBackCourseAndQueuedCleanup(){
    String id=ready(),a=asset(id);long c=course(a,"Rollback");var audit=(com.growthclub.service.AuditService)org.springframework.test.util.ReflectionTestUtils.getField(deletions,"audit");
    doThrow(new RuntimeException("audit failure")).when(audit).log(anyString(),anyString(),anyString(),anyString(),anyString(),any());
    assertThrows(RuntimeException.class,()->delete("course",String.valueOf(c)));assertNull(jdbc.queryForObject("SELECT deleted_at FROM gcw_courses WHERE id=?",java.sql.Timestamp.class,c));assertEquals("READY",assetState(a));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_deletions",Integer.class));
  }
  @Test void deletedTaskCannotBeRevivedByLateNotifications(){
    String id=ready(),a=asset(id);delete("task",id);receive(notification("TranscodeComplete","success"));cleanVideos();receive(notification("FileUploadComplete","success"));step();assertEquals("DELETED",assetState(a));assertEquals(0,((List<?>)service.tasks(1).get("items")).size());
  }
  @Test void restorationPausesCleanupUntilExplicitRecheck(){
    String id=ready(),a=asset(id);delete("task",id);deletions.validateRestored();
    var guard=new MediaRestoreGuard(jdbc,new DatabaseMutex(manager.getDataSource()),manager);guard.invalidateRestoredSessions();cleanVideos();assertEquals("DELETING",assetState(a));assertEquals("PAUSED",jdbc.queryForObject("SELECT state FROM gcw_media_deletions",String.class));
    assertThrows(ApiException.class,()->deletions.retry(jdbc.queryForObject("SELECT id FROM gcw_media_deletions",String.class)));environment.initialize();deletions.retry(jdbc.queryForObject("SELECT id FROM gcw_media_deletions",String.class));cleanVideos();assertEquals("DELETED",assetState(a));
  }
  @Test void localUploadAutomaticallyHandsOffWithoutMeetingOrPermanentLocalAsset()throws Exception{
    int files=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_files",Integer.class);
    String id=localReady();var task=service.task(id);
    assertEquals("LOCAL_UPLOAD",task.get("sourceType"));assertEquals("ABSENT",task.get("transcriptState"));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_assets",Integer.class));assertEquals(files,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_files",Integer.class));
    assertEquals(0,jdbc.queryForObject("SELECT reserved_bytes FROM gcw_media_uploads LIMIT 1",Long.class));
    assertTrue(Files.exists(root.resolve("staging/vod/test/"+id+".mp4")));
    assertEquals("LOCAL_UPLOAD",((List<Map<String,Object>>)service.assets(1,true).get("items")).getFirst().get("sourceType"));
    service.validateCourse(asset(id));assertNotNull(service.playback(asset(id),false,false,false));
    assertThrows(ApiException.class,()->service.retryTranscript(id));verifyNoInteractions(meeting);verify(download,never()).download(anyString(),any(),anyLong(),anyString(),any());
  }
  @Test void localCreatePartAndCompleteRequestsAreIdempotent(){
    var first=received();assertEquals(first.get("id"),local().get("id"));received();
    String session=Maps.text(first.get("id"));service.completeLocal(session);service.completeLocal(session);
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_video_imports",Integer.class));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_parts",Integer.class));
    assertEquals("ASSEMBLING",service.task(Maps.text(first.get("importId"))).get("state"));
    assertEquals("TENCENT_MEETING",service.task(create()).get("sourceType"));
  }
  @Test void localCreationQuotaFailureRollsBackAllThreeRecords(){
    create();jdbc.update("UPDATE gcw_video_imports SET reserved_bytes=?",props.stagingMaxBytes());
    assertEquals(507,assertThrows(ApiException.class,this::local).getStatus());
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_uploads",Integer.class));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_vod_assets",Integer.class));
  }
  @Test void localPauseBlocksNewPartsAndResumeKeepsSavedParts(){
    var u=received();String id=Maps.text(u.get("importId")),session=Maps.text(u.get("id"));
    var paused=service.action(id,"pause",Maps.integer(service.task(id).get("version"),0));
    assertThrows(ApiException.class,()->service.localPart(session,0,16,hash(new byte[16]),new java.io.ByteArrayInputStream(new byte[16])));
    service.action(id,"resume",Maps.integer(paused.get("version"),0));
    assertEquals(1,((List<?>)service.localUpload(session).get("parts")).size());service.completeLocal(session);mediaJobs.processNext();assertEquals("UPLOADING",service.task(id).get("state"));
  }
  @Test void localPauseDuringAssemblyCannotPublishOrLoseParts(){
    var u=received();String id=Maps.text(u.get("importId"));service.completeLocal(Maps.text(u.get("id")));
    clearInvocations(cloud);
    when(probe.inspect(any(),any())).thenAnswer(inv->{service.action(id,"pause",Maps.integer(service.task(id).get("version"),0));((Runnable)inv.getArgument(1)).run();return new MediaProbe.Info(10,960,540,"h264","aac");});
    mediaJobs.processNext();assertEquals("PAUSED",service.task(id).get("state"));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_parts",Integer.class));verifyNoInteractions(cloud);
    reset(probe);when(probe.inspect(any(),any())).thenReturn(new MediaProbe.Info(10,960,540,"h264","aac"));
    service.action(id,"resume",Maps.integer(service.task(id).get("version"),0));mediaJobs.processNext();assertEquals("UPLOADING",service.task(id).get("state"));
  }
  @Test void localTransientAssemblyFailureCanRetryButBadContentRequiresNewUpload()throws Exception{
    var u=received();String id=Maps.text(u.get("importId")),session=Maps.text(u.get("id"));service.completeLocal(session);
    when(probe.inspect(any(),any())).thenThrow(new ApiException(503,"media_probe_unavailable","暂不可用"));
    mediaJobs.processNext();assertEquals("FAILED",service.task(id).get("state"));assertEquals(true,service.task(id).get("canResume"));assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_media_parts",Integer.class));
    long reserved=jdbc.queryForObject("SELECT reserved_bytes FROM gcw_media_uploads WHERE id=?",Long.class,session);
    assertEquals(0L,jdbc.queryForObject("SELECT assembly_bytes FROM gcw_media_uploads WHERE id=?",Long.class,session));
    jdbc.update("UPDATE gcw_media_uploads SET reserved_bytes=? WHERE id=?",Files.getFileStore(root).getUsableSpace()+64*1024*1024L,session);
    assertEquals(507,assertThrows(ApiException.class,()->uploads.checkSpace("local-media",0)).getStatus());
    jdbc.update("UPDATE gcw_media_uploads SET reserved_bytes=? WHERE id=?",reserved,session);
    service.action(id,"resume",Maps.integer(service.task(id).get("version"),0));
    Files.write(root.resolve("staging/uploads/"+session+"/parts/0.part"),new byte[]{1});mediaJobs.processNext();
    assertEquals("FAILED",service.task(id).get("state"));assertEquals(false,service.task(id).get("canResume"));assertThrows(ApiException.class,()->service.action(id,"resume",Maps.integer(service.task(id).get("version"),0)));
  }
  @Test void localCancelDuringAssemblyPreventsHandoffAndCanClean(){
    var u=received();String id=Maps.text(u.get("importId"));service.completeLocal(Maps.text(u.get("id")));
    when(probe.inspect(any(),any())).thenAnswer(inv->{service.action(id,"cancel",Maps.integer(service.task(id).get("version"),0));return new MediaProbe.Info(10,960,540,"h264","aac");});
    mediaJobs.processNext();step();assertEquals("CANCELLED",service.task(id).get("state"));assertFalse(Files.exists(root.resolve("staging/uploads/"+u.get("id"))));assertFalse(Files.exists(root.resolve("staging/vod/test/"+id+".mp4")));verifyNoInteractions(meeting);
  }
  @Test void localUploadsAreAccountAndBusinessScopedAndExpiredSessionsAreNotResumable(){
    var u=local();String session=Maps.text(u.get("id")),id=Maps.text(u.get("importId"));
    assertThrows(ApiException.class,()->uploads.get(CourseMedia.owner(),session));
    var actor=new AuthPrincipal("2","other","admin","Other");SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(actor,null,List.of()));
    assertThrows(ApiException.class,()->service.localUpload(session));login();
    jdbc.update("UPDATE gcw_media_uploads SET expires_at=TIMESTAMPADD(SECOND,-1,NOW(3)) WHERE id=?",session);
    assertEquals(410,assertThrows(ApiException.class,()->service.completeLocal(session)).getStatus());mediaJobs.expire();
    assertEquals("FAILED",service.task(id).get("state"));assertEquals(false,service.task(id).get("canResume"));
  }
  @Test void localUnsupportedFilesAndPermissionsAreRejected(){
    var input=Maps.map("name","bad.mov","size",16,"sha256",hash(new byte[16]),"requestKey","local-upload-request-123");
    assertThrows(ApiException.class,()->service.createLocal(input));input.put("name","big.mp4");input.put("size",media.getMaxBytes()+1);assertThrows(ApiException.class,()->service.createLocal(input));
    doThrow(ApiException.forbidden("forbidden","denied")).when(member).requirePermission("manage_courses");assertThrows(ApiException.class,this::local);
  }
  @Test void localSuccessfulRetentionAndCloudDeletionReuseExistingRules(){
    String id=localReady();jdbc.update("UPDATE gcw_video_imports SET ready_at=TIMESTAMPADD(DAY,-8,NOW(3)) WHERE id=?",id);org.springframework.test.util.ReflectionTestUtils.setField(worker,"nextCleanup",0L);step();
    assertFalse(Files.exists(root.resolve("staging/vod/test/"+id+".mp4")));receive(deletion("all","success"));assertEquals("CLOUD_DELETED",assetState(asset(id)));
    assertEquals(410,assertThrows(ApiException.class,()->service.playback(asset(id),false,false,false)).getStatus());verifyNoInteractions(meeting);
  }
  @Test void localInterruptedHandoffCanRebuildFromRetainedParts()throws Exception{
    var u=received();String id=Maps.text(u.get("importId")),session=Maps.text(u.get("id"));service.completeLocal(session);
    Path dest=root.resolve("staging/vod/test/"+id+".mp4");Files.createDirectories(dest.getParent());Files.write(dest,new byte[16]);
    jdbc.update("UPDATE gcw_media_uploads SET state='PROCESSING',lease_token='old',lease_until=TIMESTAMPADD(SECOND,-1,NOW(3)) WHERE id=?",session);
    mediaJobs.processNext();assertEquals("UPLOADING",service.task(id).get("state"));assertEquals(hash(new byte[16]),hash(Files.readAllBytes(dest)));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_video_imports",Integer.class));
  }
  @Test void localRestoreInvalidatesBrowserUploadsAndKeepsCloudStagesPaused(){
    var u=received();String id=Maps.text(u.get("importId"));
    var guard=new MediaRestoreGuard(jdbc,new DatabaseMutex(manager.getDataSource()),manager);guard.invalidateRestoredSessions();
    assertEquals("FAILED",service.task(id).get("state"));assertEquals(false,service.task(id).get("canResume"));
    assertEquals("INVALIDATED",service.localUpload(Maps.text(u.get("id"))).get("state"));
    assertThrows(ApiException.class,()->service.completeLocal(Maps.text(u.get("id"))));
  }
  @Test void localProvidedRegressionSamplePassesRealProbeAndFullPipeline()throws Exception{
    String sample=System.getenv("GCW_LOCAL_VIDEO_SAMPLE"),ffprobe=System.getenv("GCW_TEST_FFPROBE");
    Assumptions.assumeTrue(sample!=null&&ffprobe!=null,"Optional user video/ffprobe not configured");
    byte[] bytes=Files.readAllBytes(Path.of(sample));media.setFfprobe(ffprobe);
    mediaJobs=new MediaJobs(jdbc,media,uploads,locations,new DatabaseMutex(manager.getDataSource()),mock(SharedBlobStore.class),mock(com.growthclub.mapper.FileMapper.class),new MediaProbe(media,JSON),manager);
    var u=service.createLocal(Maps.map("name","惯例表-本地上传回归.mp4","size",bytes.length,"sha256",hash(bytes),"requestKey","provided-regression-sample"));
    String session=Maps.text(u.get("id")),id=Maps.text(u.get("importId"));
    service.localPart(session,0,bytes.length,hash(bytes),new java.io.ByteArrayInputStream(bytes));service.completeLocal(session);mediaJobs.processNext();
    assertEquals("UPLOADING",service.task(id).get("state"));step();step();assertEquals("READY",service.task(id).get("state"));
    assertEquals(854,jdbc.queryForObject("SELECT width FROM gcw_vod_assets WHERE id=?",Integer.class,asset(id)));
    assertNotNull(service.playback(asset(id),false,false,false));verifyNoInteractions(meeting);
  }
  @Test void fullImportKeepsInternalTranscriptAndUsesShortLivedVariants(){
    String id=ready(),asset=asset(id);assertEquals("内部逐字稿",service.transcript(asset));
    var play=service.playback(asset,false,false,false);assertEquals("VOD",play.get("sourceType"));assertEquals(false,play.get("canDownload"));assertTrue(play.get("url").toString().contains("m3u8"));
    assertEquals(403,assertThrows(ApiException.class,()->service.playback(asset,false,false,true)).getStatus());
    assertTrue(service.playback(asset,false,true,true).get("url").toString().contains("mp4"));
    assertFalse(JSON.valueToTree(service.task(id)).toString().contains("myqcloud"));
    assertFalse(JSON.valueToTree(service.assets(1,false)).toString().contains("Signature"));
  }
  @Test void concurrentDuplicateImportsReserveOnce()throws Exception{
    try(var pool=Executors.newFixedThreadPool(2)){
      var first=pool.submit(()->{login();try{return create();}finally{SecurityContextHolder.clearContext();}});
      var second=pool.submit(()->{login();try{return create();}finally{SecurityContextHolder.clearContext();}});
      assertEquals(first.get(10,TimeUnit.SECONDS),second.get(10,TimeUnit.SECONDS));
    }
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_video_imports",Integer.class));
  }
  @Test void pauseResumeAndStaleCommandsCannotOverwriteState(){
    String id=create();var paused=service.action(id,"pause",Maps.integer(service.task(id).get("version"),0));step();assertEquals("PAUSED",service.task(id).get("state"));
    assertThrows(ApiException.class,()->service.action(id,"resume",0));service.action(id,"resume",Maps.integer(paused.get("version"),0));
    step();assertEquals("DOWNLOADING",service.task(id).get("state"));
  }
  @Test void crossEnvironmentRestoreOrAssetAccessIsRejected(){
    String id=ready();var other=new VodEnvironment(jdbc,properties("prod"));assertEquals("vod_environment_mismatch",assertThrows(ApiException.class,other::check).getErrorCode());
    assertThrows(ApiException.class,other::initialize);
    jdbc.update("UPDATE gcw_vod_assets SET environment='prod'");assertEquals(404,assertThrows(ApiException.class,()->service.playback(asset(id),true,true,false)).getStatus());
  }
  @Test void cloudOwnershipMismatchPreventsPlaybackAndDeletion(){
    String id=ready(),asset=asset(id);when(cloud.info(any(),any())).thenReturn(JSON.valueToTree(Map.of("AppId","app-else","ReferenceId","foreign","CateId",123,"Status","Normal")));
    assertThrows(ApiException.class,()->service.playback(asset,false,false,false));service.remove(asset);cleanVideos();assertEquals("DELETING",assetState(asset));verify(cloud,never()).delete(anyString());
  }
  @Test void referencedAssetCannotBeDeletedOrNonReadyAssetAttached(){
    String id=create(),asset=asset(id);assertThrows(ApiException.class,()->service.validateCourse(asset));for(int i=0;i<4;i++)step();
    jdbc.update("UPDATE gcw_courses SET vod_asset_id=?,source_type='VOD' WHERE id=(SELECT id FROM (SELECT MIN(id) AS id FROM gcw_courses) c)",asset);
    assertThrows(ApiException.class,()->service.remove(asset));verify(cloud,never()).delete(anyString());
  }
  @Test void failedTransferRetriesThenStopsWithActionableState()throws Exception{
    String id=create();step();doThrow(new java.io.IOException("secret URL must not leak")).when(download).download(anyString(),any(),anyLong(),anyString(),any());
    for(int i=0;i<4;i++)step();var job=service.task(id);assertEquals("FAILED",job.get("state"));assertFalse(job.get("errorMessage").toString().contains("secret"));assertEquals(4,job.get("retryCount"));
  }
  @Test void restartUsesExistingCloudIdInsteadOfCreatingDuplicate(){
    String id=create();step();step();step();assertEquals("TRANSCODING",service.task(id).get("state"));
    jdbc.update("UPDATE gcw_video_imports SET state='UPLOADING' WHERE id=?",id);step();assertEquals("TRANSCODING",service.task(id).get("state"));verify(cloud,times(1)).create(anyString(),anyString(),anyLong());
  }
  @Test void callbackIsAuthenticatedIdempotentAndCannotPublish(){
    String id=ready();String body="{\"VideoId\":\""+cloudId+"\",\"EventType\":\"TranscodeComplete\",\"Status\":\"success\",\"EventTime\":\"2026-12-30T12:00:00Z\"}";
    var callback=new VodCallback(props,environment,jdbc,JSON,manager,availability);var request=new MockHttpServletRequest();request.setContent(body.getBytes());
    assertThrows(ApiException.class,()->callback.receive(request));
    String time=Long.toString(java.time.Instant.now().getEpochSecond());request.addHeader("X-VOD-TIMESTAMP",time);request.addHeader("X-VOD-SIGNATURE",VodCallback.digest("MD5",props.callbackUrl()+"|"+time+"|"+props.callbackKey()));
    assertDoesNotThrow(()->callback.receive(request));var duplicate=new MockHttpServletRequest();duplicate.setContent(body.getBytes());duplicate.addHeader("X-VOD-TIMESTAMP",time);duplicate.addHeader("X-VOD-SIGNATURE",VodCallback.digest("MD5",props.callbackUrl()+"|"+time+"|"+props.callbackKey()));assertDoesNotThrow(()->callback.receive(duplicate));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_vod_events",Integer.class));assertEquals("READY",service.task(id).get("state"));
  }
  @Test void disabledAccountPermissionsAreEnforced(){doThrow(ApiException.forbidden("forbidden","denied")).when(member).requirePermission("manage_courses");assertThrows(ApiException.class,()->service.recordings(1,10,1));assertThrows(ApiException.class,()->service.assets(1,false));}
  @Test void restorePauseBlocksWorkersButPreservesPublishedReadAccess(){String id=ready();jdbc.update("UPDATE gcw_vod_environment SET operations_paused=1");assertThrows(ApiException.class,environment::configured);assertNotNull(service.playback(asset(id),false,false,false));environment.initialize();assertDoesNotThrow(environment::configured);}
  @Test void transcriptRetryCannotFailReadyVideo(){
    String id=ready();service.retryTranscript(id);when(meeting.files(anyString())).thenThrow(new RuntimeException("unavailable"));step();
    assertEquals("READY",service.task(id).get("state"));assertEquals("FAILED",service.task(id).get("transcriptState"));
    assertEquals("READY",jdbc.queryForObject("SELECT state FROM gcw_vod_assets WHERE id=?",String.class,asset(id)));
  }
  @Test void deletedRecordingCanBeImportedAgain(){
    String id=ready();service.remove(asset(id));cleanVideos();cloudState=null;String next=create();assertNotEquals(id,next);
    assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_vod_assets",Integer.class));
    assertEquals(next,create());
  }
  @Test void activeTransferMustFinishBeforeDeletion(){
    String id=create();jdbc.update("UPDATE gcw_video_imports SET lease_token='active',lease_until=TIMESTAMPADD(SECOND,90,NOW(3)) WHERE id=?",id);
    service.action(id,"cancel",Maps.integer(service.task(id).get("version"),0));
    assertDoesNotThrow(()->service.remove(asset(id)));assertEquals("DELETING",service.task(id).get("state"));verify(cloud,never()).delete(anyString());
  }
  @Test void modifiedLocalSourceIsNotUploaded()throws Exception{
    String id=create();step();step();Path source=root.resolve("staging/vod/test/"+id+".mp4");Files.write(source,new byte[]{1,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0});step();
    assertEquals("FAILED",service.task(id).get("state"));verify(cloud,never()).upload(any(),anyString(),anyInt(),any(),anyLong(),anyLong());
  }
  @Test void successfulRetentionCleansOnlyTheExpiredSource()throws Exception{
    String id=ready();Path source=root.resolve("staging/vod/test/"+id+".mp4");assertTrue(Files.exists(source));
    jdbc.update("UPDATE gcw_video_imports SET ready_at=TIMESTAMPADD(DAY,-8,NOW(3)) WHERE id=?",id);
    org.springframework.test.util.ReflectionTestUtils.setField(worker,"nextCleanup",0L);step();
    assertFalse(Files.exists(source));assertNotNull(service.task(id).get("cleanedAt"));assertEquals("内部逐字稿",service.transcript(asset(id)));verify(cloud,never()).delete(anyString());
  }
  @Test void stagingBudgetIncludesExistingReservations(){
    create();jdbc.update("UPDATE gcw_video_imports SET reserved_bytes=?",props.stagingMaxBytes());
    assertEquals(507,assertThrows(ApiException.class,()->service.create("meeting2","file1")).getStatus());
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_video_imports",Integer.class));
  }
  @Test void resumedUploadSkipsPartsAlreadyStoredInOss(){
    String id=create();step();step();doThrow(new RuntimeException("retry")).when(cloud).complete(any(),anyString(),anyList());step();
    when(cloud.parts(any(),anyString())).thenReturn(List.of(new VodCloud.Part(1,"etag",16)));
    doAnswer(inv->{cloudState="Normal";return null;}).when(cloud).complete(any(),anyString(),anyList());step();
    assertEquals("TRANSCODING",service.task(id).get("state"));verify(cloud,times(1)).upload(any(),anyString(),anyInt(),any(),anyLong(),anyLong());verify(cloud,times(1)).create(anyString(),anyString(),anyLong());
  }
  MockHttpServletRequest request(String body){
    var request=new MockHttpServletRequest();request.setContent(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    String time=Long.toString(java.time.Instant.now().getEpochSecond());request.addHeader("X-VOD-TIMESTAMP",time);request.addHeader("X-VOD-SIGNATURE",VodCallback.digest("MD5",props.callbackUrl()+"|"+time+"|"+props.callbackKey()));return request;
  }
  VodCallback callback(){return new VodCallback(props,environment,jdbc,JSON,manager,availability);}
  String notification(String type,String status){return "{\"EventType\":\""+type+"\",\"EventTime\":\"2026-12-30T12:00:00Z\",\"VideoId\":\""+cloudId+"\",\"Status\":\""+status+"\"}";}
  String deletion(String type,String status){return "{\"EventType\":\"DeleteMediaComplete\",\"EventTime\":\"2026-12-30T12:00:00Z\",\"MediaId\":\""+cloudId+"\",\"MediaType\":\"video\",\"DeleteType\":\""+type+"\",\"Status\":\""+status+"\"}";}
  void receive(String body){assertDoesNotThrow(()->callback().receive(request(body)));}
  String assetState(String id){return jdbc.queryForObject("SELECT state FROM gcw_vod_assets WHERE id=?",String.class,id);}
  void verifyAssets(){jdbc.update("UPDATE gcw_vod_assets SET next_check_at=NOW(3)");availability.runOnce();}
  @Test void callbackTransactionRollsBackEventAndCanRetry(){
    ready();clearInvocations(cloud);var failing=mock(VodAvailability.class);doThrow(new IllegalStateException("simulated db failure")).when(failing).scheduleLocked(anyMap());
    var handler=new VodCallback(props,environment,jdbc,JSON,manager,failing);String body=notification("FileUploadComplete","success");
    assertThrows(IllegalStateException.class,()->handler.receive(request(body)));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_vod_events",Integer.class));
    receive(body);assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_vod_events",Integer.class));
    verifyNoInteractions(cloud);
  }
  @Test void malformedCallbacksAndForeignResourcesCannotMutateLocalAssets(){
    String id=ready(),a=asset(id);
    for(String body:List.of("[]","{","null",notification("FileUploadComplete","invalid"),notification("FileUploadComplete","success")+" {}"))assertThrows(ApiException.class,()->callback().receive(request(body)));
    assertEquals(413,assertThrows(ApiException.class,()->callback().receive(request("x".repeat(65537)))).getStatus());
    receive("{\"EventType\":\"SnapshotComplete\"}");receive(deletion("all","success").replace("\"video\"","\"image\""));
    receive(notification("FileUploadComplete","success").replace(cloudId,"foreign"));
    jdbc.update("UPDATE gcw_vod_assets SET environment='prod'");receive(deletion("all","success"));
    assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_vod_events",Integer.class));assertEquals("READY",assetState(a));
  }
  @Test void canonicalDuplicateDoesNotPersistRawPayloadOrWakeTwice()throws Exception{
    String id=ready(),body=notification("FileUploadComplete","success");var node=JSON.readTree(body);((com.fasterxml.jackson.databind.node.ObjectNode)node).put("FileUrl","https://example.test?Signature=secret").put("Extend","private-text");receive(node.toString());
    int version=jdbc.queryForObject("SELECT check_version FROM gcw_vod_assets",Integer.class);
    var reordered=new TreeMap<String,Object>(Comparator.reverseOrder());node.fields().forEachRemaining(e->reordered.put(e.getKey(),e.getValue()));receive(JSON.writeValueAsString(reordered));
    assertEquals(version,jdbc.queryForObject("SELECT check_version FROM gcw_vod_assets",Integer.class));
    String summary=jdbc.queryForObject("SELECT summary FROM gcw_vod_events",String.class);assertFalse(summary.contains("secret"));assertFalse(summary.contains("private-text"));assertEquals("READY",service.task(id).get("state"));
  }
  @Test void terminalEventBeforeUploadingTransitionIsConsumedLater(){
    String id=create();step();step();step();
    jdbc.update("UPDATE gcw_video_imports SET state='UPLOADING' WHERE id=?",id);
    when(cloud.playback(anyString())).thenReturn(List.of());receive(notification("TranscodeComplete","fail"));
    step();assertEquals("TRANSCODING",service.task(id).get("state"));
    for(int attempt=0;attempt<3;attempt++){
      step();assertEquals(attempt+1,jdbc.queryForObject("SELECT transcode_verified_attempts FROM gcw_video_imports",Integer.class));
      long delay=jdbc.queryForObject("SELECT TIMESTAMPDIFF(SECOND,NOW(3),next_attempt_at) FROM gcw_video_imports",Long.class);
      assertTrue(delay<=new int[]{5,30,120}[attempt]&&delay>=new int[]{5,30,120}[attempt]-2);
    }
    step();assertEquals("FAILED",service.task(id).get("state"));assertEquals("vod_transcode_incomplete",service.task(id).get("errorCode"));
  }
  @Test void partialStreamFailureDoesNotFailImportOrRegressReady(){
    String id=create();step();step();step();receive(notification("StreamTranscodeComplete","fail"));
    when(cloud.playback(anyString())).thenReturn(List.of(new VodCloud.Variant("https://example.test/v.mp4","mp4","LD",960,540,500)));step();assertEquals("TRANSCODING",service.task(id).get("state"));
    receive(notification("TranscodeComplete","fail"));step();assertEquals("TRANSCODING",service.task(id).get("state"));
    when(cloud.playback(anyString())).thenReturn(List.of(new VodCloud.Variant("https://example.test/v.mp4","mp4","LD",960,540,500),new VodCloud.Variant("https://example.test/v.m3u8","m3u8","LD",960,540,500)));step();assertEquals("READY",service.task(id).get("state"));
    receive(notification("FileUploadComplete","fail"));step();assertEquals("READY",service.task(id).get("state"));assertEquals("READY",assetState(asset(id)));
  }
  @Test void callbacksDoNotResumePausedOrCancelledTasks(){
    String id=create();step();step();step();service.action(id,"pause",Maps.integer(service.task(id).get("version"),0));
    receive(notification("TranscodeComplete","success"));step();assertEquals("PAUSED",service.task(id).get("state"));
    service.action(id,"cancel",Maps.integer(service.task(id).get("version"),0));receive(notification("StreamTranscodeComplete","success"));step();assertEquals("CANCELLED",service.task(id).get("state"));
  }
  @Test void fullDeletionKeepsCourseTranscriptAndSuccessfulHistory()throws Exception{
    String id=ready(),a=asset(id);
    jdbc.update("UPDATE gcw_courses SET source_type='VOD',vod_asset_id=? WHERE id=(SELECT id FROM (SELECT MIN(id) AS id FROM gcw_courses) c)",a);
    long course=jdbc.queryForObject("SELECT id FROM gcw_courses WHERE vod_asset_id=?",Long.class,a);
    jdbc.update("INSERT INTO gcw_posts(user_id,body,kind,course_id) VALUES('vod-callback-acceptance','保留课程作业','assignment',?)",course);
    jdbc.update("INSERT INTO gcw_learning_progress(user_id,course_id) VALUES('vod-callback-acceptance',?) ON DUPLICATE KEY UPDATE course_id=VALUES(course_id)",course);
    jdbc.update("INSERT INTO gcw_course_views(user_id,course_id,last_position) VALUES('vod-callback-acceptance',?,42) ON DUPLICATE KEY UPDATE last_position=42",course);
    var configuration=new org.apache.ibatis.session.Configuration();configuration.addMapper(com.growthclub.mapper.MemberMapper.class);
    var factory=new org.mybatis.spring.SqlSessionFactoryBean();factory.setDataSource(manager.getDataSource());factory.setConfiguration(configuration);
    var mapper=new org.mybatis.spring.SqlSessionTemplate(factory.getObject()).getMapper(com.growthclub.mapper.MemberMapper.class);
    assertTrue(Maps.flag(mapper.listPublishedCourses().stream().filter(c->Maps.longValue(c.get("id"))==course).findFirst().orElseThrow().get("video_available")));
    int courses=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_courses",Integer.class);
    receive(deletion("all","success"));assertEquals("CLOUD_DELETED",assetState(a));assertEquals("READY",service.task(id).get("state"));
    assertEquals(courses,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_courses",Integer.class));assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_courses WHERE vod_asset_id=?",Integer.class,a));
    assertFalse(Maps.flag(mapper.listPublishedCourses().stream().filter(c->Maps.longValue(c.get("id"))==course).findFirst().orElseThrow().get("video_available")));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_posts WHERE user_id='vod-callback-acceptance' AND course_id=?",Integer.class,course));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_learning_progress WHERE user_id='vod-callback-acceptance' AND course_id=?",Integer.class,course));
    assertEquals(42,jdbc.queryForObject("SELECT last_position FROM gcw_course_views WHERE user_id='vod-callback-acceptance' AND course_id=?",Integer.class,course));
    assertEquals("内部逐字稿",service.transcript(a));assertTrue(Files.exists(root.resolve("staging/vod/test/"+id+".mp4")));
    assertEquals(410,assertThrows(ApiException.class,()->service.playback(a,false,true,false)).getStatus());
    assertEquals("vod_video_unavailable",assertThrows(ApiException.class,()->service.playback(a,true,true,true)).getErrorCode());assertThrows(ApiException.class,()->service.validateCourse(a));
    receive(notification("TranscodeComplete","success"));verifyAssets();step();assertEquals("CLOUD_DELETED",assetState(a));
    clearInvocations(cloud);receive(deletion("all","success"));verifyNoInteractions(cloud);
    jdbc.update("DELETE FROM gcw_posts WHERE user_id='vod-callback-acceptance'");jdbc.update("DELETE FROM gcw_learning_progress WHERE user_id='vod-callback-acceptance'");jdbc.update("DELETE FROM gcw_course_views WHERE user_id='vod-callback-acceptance'");
  }
  @Test void sourceOrPartialDeletionKeepsAnyPlayableOutputAndCanRecover(){
    String id=ready(),a=asset(id);receive(deletion("mezzanine","success"));verifyAssets();assertEquals("READY",assetState(a));
    when(cloud.playback(anyString())).thenReturn(List.of(new VodCloud.Variant("https://example.test/v.m3u8","m3u8","LD",960,540,500)));
    receive(deletion("stream","success"));verifyAssets();assertEquals("READY",assetState(a));assertTrue(service.playback(a,true,false,false).get("url").toString().contains("m3u8"));
    when(cloud.playback(anyString())).thenReturn(List.of());verifyAssets();assertEquals("UNAVAILABLE",assetState(a));assertEquals(503,assertThrows(ApiException.class,()->service.playback(a,false,false,false)).getStatus());
    when(cloud.playback(anyString())).thenReturn(List.of(new VodCloud.Variant("https://example.test/v.mp4","mp4","LD",960,540,500)));verifyAssets();assertEquals("READY",assetState(a));assertDoesNotThrow(()->service.validateCourse(a));
  }
  @Test void failedDeleteAndTransientErrorsDoNotDisableReadyVideo(){
    String id=ready(),a=asset(id);receive(deletion("all","fail"));assertEquals("READY",assetState(a));verifyAssets();assertEquals("READY",assetState(a));
    when(cloud.info(any(),any())).thenThrow(VodErrors.unavailable("vod_auth_failed","permission denied"));verifyAssets();verifyAssets();assertEquals("READY",assetState(a));assertNull(jdbc.queryForObject("SELECT missing_since FROM gcw_vod_assets",java.sql.Timestamp.class));
    doThrow(new RuntimeException("timeout")).when(cloud).info(any(),any());verifyAssets();assertEquals("READY",assetState(a));
  }
  @Test void missedDeleteNeedsTwoDefinitiveChecksThirtySecondsApart(){
    String id=ready(),a=asset(id);cloudState=null;verifyAssets();assertEquals("READY",assetState(a));verifyAssets();assertEquals("READY",assetState(a));
    assertEquals(503,assertThrows(ApiException.class,()->service.playback(a,false,false,false)).getStatus());
    jdbc.update("UPDATE gcw_vod_assets SET missing_since=TIMESTAMPADD(SECOND,-31,NOW(3))");verifyAssets();assertEquals("CLOUD_DELETED",assetState(a));
    assertEquals(410,assertThrows(ApiException.class,()->service.playback(a,false,false,false)).getStatus());
  }
  @Test void deletionInvalidatesInflightImportAndDoesNotTriggerCleanup(){
    String id=create();step();step();step();String a=asset(id);
    doAnswer(inv->{receive(deletion("all","success"));return List.of(new VodCloud.Variant("https://example.test/v.mp4","mp4","LD",960,540,500),new VodCloud.Variant("https://example.test/v.m3u8","m3u8","LD",960,540,500));}).when(cloud).playback(anyString());
    step();assertEquals("CLOUD_DELETED",assetState(a));assertEquals("FAILED",service.task(id).get("state"));assertThrows(ApiException.class,()->service.action(id,"resume",Maps.integer(service.task(id).get("version"),0)));
    step();assertTrue(Files.exists(root.resolve("staging/vod/test/"+id+".mp4")));assertNull(service.task(id).get("cleanedAt"));
  }
  @Test void deletedRecordingCanReimportAndOldNotificationsCannotChangeNewAsset(){
    String old=ready(),oldAsset=asset(old),oldVideo=cloudId;receive(deletion("all","success"));
    cloudState=null;cloudId="abcdef0123456789abcdef0123456789ab";String next=create();assertNotEquals(old,next);String newAsset=asset(next);
    receive(deletion("all","success").replace(cloudId,oldVideo));receive(notification("TranscodeComplete","success").replace(cloudId,oldVideo));
    assertEquals("CLOUD_DELETED",assetState(oldAsset));assertEquals("IMPORTING",assetState(newAsset));assertEquals("QUEUED",service.task(next).get("state"));
    clearInvocations(cloud);assertDoesNotThrow(()->service.remove(oldAsset));verifyNoInteractions(cloud);
    cleanVideos();assertEquals("DELETED",assetState(oldAsset));assertEquals("IMPORTING",assetState(newAsset));
  }
  @Test void verificationResultCannotOverwriteConcurrentDeletion(){
    String id=ready(),a=asset(id);var original=cloud.info(cloudId,null);
    when(cloud.info(any(),any())).thenAnswer(inv->{receive(deletion("all","success"));return original;});verifyAssets();assertEquals("CLOUD_DELETED",assetState(a));
  }
  @Test void restoredPauseLeavesCallbacksRetryableAndVerifierInactive(){
    String id=ready();jdbc.update("UPDATE gcw_vod_environment SET operations_paused=1");
    int version=jdbc.queryForObject("SELECT check_version FROM gcw_vod_assets",Integer.class);
    availability.requestCheck(service.asset(asset(id),false));assertEquals(version,jdbc.queryForObject("SELECT check_version FROM gcw_vod_assets",Integer.class));
    assertThrows(ApiException.class,()->callback().receive(request(deletion("all","success"))));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_vod_events",Integer.class));
    clearInvocations(cloud);verifyAssets();verifyNoInteractions(cloud);assertEquals("READY",assetState(asset(id)));
    environment.initialize();receive(deletion("all","success"));assertEquals("CLOUD_DELETED",assetState(asset(id)));
  }
  @Test void restoreWaitsForInflightVerificationAndBlocksNewVerification()throws Exception{
    String id=ready(),a=asset(id);var info=cloud.info(cloudId,null);
    var started=new CountDownLatch(1);var finish=new CountDownLatch(1);
    when(cloud.info(any(),any())).thenAnswer(inv->{started.countDown();assertTrue(finish.await(10,TimeUnit.SECONDS));return info;});
    var mutex=new DatabaseMutex(manager.getDataSource());var guard=new MediaRestoreGuard(jdbc,mutex,manager);
    try(var pool=Executors.newFixedThreadPool(2)){
      var checking=pool.submit(this::verifyAssets);assertTrue(started.await(5,TimeUnit.SECONDS));
      var restoring=pool.submit(()->new org.springframework.transaction.support.TransactionTemplate(manager).executeWithoutResult(status->{
        guard.begin();
        assertEquals("media_busy",assertThrows(ApiException.class,()->mutex.acquire("vod-availability",0)).getErrorCode());
        guard.invalidateRestoredSessions();
      }));
      try{
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(jdbc.queryForObject("SELECT paused FROM gcw_media_control WHERE id=1",Integer.class)==0&&System.nanoTime()<deadline)Thread.sleep(20);
        assertEquals(1,jdbc.queryForObject("SELECT paused FROM gcw_media_control WHERE id=1",Integer.class));
      }finally{finish.countDown();}
      checking.get(10,TimeUnit.SECONDS);restoring.get(10,TimeUnit.SECONDS);
    }
    assertEquals("READY",assetState(a));assertEquals(1,jdbc.queryForObject("SELECT operations_paused FROM gcw_vod_environment",Integer.class));
    assertEquals(0,jdbc.queryForObject("SELECT paused FROM gcw_media_control WHERE id=1",Integer.class));
  }
  @Test void cloudCompletionWithoutTerminalNotificationStillHasBoundedRetries(){
    String id=create();step();step();step();when(cloud.playback(anyString())).thenReturn(List.of());
    for(int attempt=0;attempt<4;attempt++)step();assertEquals("FAILED",service.task(id).get("state"));assertEquals("vod_transcode_incomplete",service.task(id).get("errorCode"));
  }
  @Test void verifierIsIndependentOfImportMutexAndResumesFromPersistedChecks(){
    String id=ready(),a=asset(id);cloudState=null;var mutex=new DatabaseMutex(manager.getDataSource());
    try(var lock=mutex.acquire("vod-worker",0)){verifyAssets();assertNotNull(jdbc.queryForObject("SELECT missing_since FROM gcw_vod_assets",java.sql.Timestamp.class));}
    availability.close();availability=new VodAvailability(jdbc,props,environment,cloud,download,mutex,manager);
    jdbc.update("UPDATE gcw_vod_assets SET missing_since=TIMESTAMPADD(SECOND,-31,NOW(3))");verifyAssets();assertEquals("CLOUD_DELETED",assetState(a));
  }
  @Test void verifierProcessesAtMostTwentyDueAssetsPerBatch(){
    String id=ready(),a=asset(id);
    for(int n=0;n<24;n++){
      String next=UUID.randomUUID().toString();
      jdbc.update("INSERT INTO gcw_vod_assets(id,environment,app_id,owner_id,category_id,template_group_id,name,meeting_record_id,record_file_id,video_id,state,next_check_at) SELECT ?,environment,app_id,owner_id,category_id,template_group_id,name,?,record_file_id,?,'READY',NOW(3) FROM gcw_vod_assets WHERE id=?",next,"meeting-"+n,"video-"+n,a);
      jdbc.update("INSERT INTO gcw_video_imports(id,asset_id,environment,storage_location_id,expected_bytes,reserved_bytes,reference_id,state) SELECT ?,?,environment,storage_location_id,expected_bytes,0,?,'READY' FROM gcw_video_imports WHERE id=?",UUID.randomUUID().toString(),next,"growth-test-"+next,id);
    }
    clearInvocations(cloud);doThrow(VodErrors.unavailable("vod_auth_failed","permission denied")).when(cloud).info(any(),any());verifyAssets();verify(cloud,times(20)).info(any(),any());
  }
  @Test void callbackHttpContractIsPlainOkAndFailuresAreNonSuccess()throws Exception{
    ready();var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(callback()).setControllerAdvice(new com.growthclub.common.GlobalExceptionHandler()).build();
    String body=notification("FileUploadComplete","success"),time=Long.toString(java.time.Instant.now().getEpochSecond()),signature=VodCallback.digest("MD5",props.callbackUrl()+"|"+time+"|"+props.callbackKey());
    mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/vod/callback").contentType("application/json").content(body)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
    mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/vod/callback").header("X-VOD-TIMESTAMP",time).header("X-VOD-SIGNATURE",signature).contentType("application/json").content(body)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().json("{\"ok\":true}",org.springframework.test.json.JsonCompareMode.STRICT));
  }
}
