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
  static VodProperties properties(String env){return new VodProperties(true,env,"cn-shanghai","app-1000000","key","secret","123","aacb547346d615b26f9f9aecaba4e4e0","oss",600,"https://example.test/api/vod/callback","ExampleKey123",21474836480L,7,false);}
  @BeforeAll static void database(){
    String url=System.getenv("GCW_VOD_TEST_DB_URL");
    if(!url.startsWith("jdbc:mysql://127.0.0.1:")||!url.contains("/gcw_file_test_media_vod"))throw new IllegalArgumentException("An isolated local database is required");
    var data=new DriverManagerDataSource(url,"gcw_test","gcw_test_only");jdbc=new JdbcTemplate(data);manager=new DataSourceTransactionManager(data);Flyway.configure().dataSource(data).load().migrate();
  }
  @BeforeEach void setup()throws Exception{
    jdbc.update("UPDATE gcw_courses SET vod_asset_id=NULL,source_type='EXTERNAL'");
    for(String table:List.of("gcw_vod_events","gcw_vod_parts","gcw_video_imports","gcw_vod_assets","gcw_vod_environment"))jdbc.update("DELETE FROM "+table);
    jdbc.update("UPDATE gcw_media_control SET paused=0 WHERE id=1");
    root=Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")),"vod-test-");Files.writeString(root.resolve(".volume-id"),"vod-tests");
    var media=new MediaProperties();media.setEnabled(true);media.setMinFreeBytes(0);media.setMinFreeRatio(0);
    var loc=new MediaProperties.Location();loc.setRoot(root.toString());loc.setVolumeId("vod-tests");loc.setRequireSeparateFilesystem(false);media.getLocations().put("local-media",loc);
    locations=new StorageLocations(new AppProperties(null,null,null,new AppProperties.Storage("local",root.toString(),"",2097152,104857600),null),media);
    var mutex=new DatabaseMutex(manager.getDataSource());var uploads=new MediaUploads(jdbc,media,locations,mutex,manager);
    props=properties("test");environment=new VodEnvironment(jdbc,props);environment.initialize();
    member=mock(MemberService.class);meeting=mock(MeetingGateway.class);cloud=mock(VodCloud.class);download=mock(MediaDownload.class);
    when(meeting.files(anyString())).thenReturn(List.of(new MeetingGateway.RecordingFile("file1","测试会议",16,"https://test.myqcloud.com/file.mp4","https://test.myqcloud.com/file.txt")));
    when(download.describe(anyString())).thenReturn(new MediaDownload.Metadata(16,"\"etag\""));
    doAnswer(inv->{Path p=inv.getArgument(1);Files.createDirectories(p.getParent());Files.write(p,new byte[16]);((LongConsumer)inv.getArgument(4)).accept(16);return null;}).when(download).download(anyString(),any(),anyLong(),anyString(),any());
    when(download.text(anyString(),anyInt())).thenReturn("内部逐字稿".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    var probe=mock(MediaProbe.class);when(probe.inspect(any(),any())).thenReturn(new MediaProbe.Info(10,960,540,"h264","aac"));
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
    service=new VodService(jdbc,props,environment,meeting,cloud,download,media,uploads,locations,member,mock(com.growthclub.service.AuditService.class),manager);
    worker=new VodWorker(jdbc,props,environment,service,meeting,cloud,download,locations,uploads,probe,mutex,manager);
    login();
  }
  static void login(){var actor=new AuthPrincipal("1","admin","admin","Admin");SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(actor,null,List.of()));}
  @AfterEach void close(){worker.close();SecurityContextHolder.clearContext();}
  String create(){return Maps.text(service.create("meeting1","file1").get("id"));}
  void step(){jdbc.update("UPDATE gcw_video_imports SET next_attempt_at=NOW(3)");worker.runOnce();}
  String ready(){String id=create();for(int i=0;i<4;i++)step();assertEquals("READY",service.task(id).get("state"));return id;}
  String asset(String id){return Maps.text(service.task(id).get("assetId"));}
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
    assertThrows(ApiException.class,()->service.playback(asset,false,false,false));assertThrows(ApiException.class,()->service.remove(asset));verify(cloud,never()).delete(anyString());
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
    String id=ready();String body="{\"VideoId\":\""+cloudId+"\",\"EventType\":\"TranscodeComplete\"}";
    var callback=new VodCallback(props,environment,jdbc,JSON);var request=new MockHttpServletRequest();request.setContent(body.getBytes());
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
    String id=ready();service.remove(asset(id));cloudState=null;String next=create();assertNotEquals(id,next);
    assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM gcw_vod_assets",Integer.class));
    assertEquals(next,create());
  }
  @Test void activeTransferMustFinishBeforeDeletion(){
    String id=create();jdbc.update("UPDATE gcw_video_imports SET lease_token='active',lease_until=TIMESTAMPADD(SECOND,90,NOW(3)) WHERE id=?",id);
    service.action(id,"cancel",Maps.integer(service.task(id).get("version"),0));
    assertThrows(ApiException.class,()->service.remove(asset(id)));verify(cloud,never()).delete(anyString());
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
}
