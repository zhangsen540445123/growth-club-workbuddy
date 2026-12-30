package com.growthclub.vod;

import com.growthclub.common.ApiException;
import com.growthclub.media.MediaProperties;
import com.growthclub.media.MediaUploads;
import com.growthclub.media.StorageLocations;
import com.growthclub.service.AuditService;
import com.growthclub.service.MemberService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VodRecordingFilesTest {
  @Mock JdbcTemplate jdbc;
  @Mock VodProperties props;
  @Mock VodEnvironment environment;
  @Mock MeetingGateway meeting;
  @Mock VodCloud cloud;
  @Mock MediaDownload download;
  @Mock MediaProperties media;
  @Mock MediaUploads uploads;
  @Mock StorageLocations locations;
  @Mock MemberService member;
  @Mock AuditService audit;
  @Mock PlatformTransactionManager manager;
  @InjectMocks VodService service;

  private MeetingGateway.RecordingFile file(String id,long size,String url){
    return new MeetingGateway.RecordingFile(id,id+".mp4",size,url,"");
  }
  @AfterEach void listingNeverStartsAnImport(){
    verifyNoInteractions(jdbc,cloud,uploads,audit,manager);
    verifyNoMoreInteractions(download);
  }
  @Test void existingSizeSkipsMetadataProbeAndPreservesFileContract(){
    when(meeting.files("record")).thenReturn(List.of(new MeetingGateway.RecordingFile("file","video.mp4",70801828L,"https://media.myqcloud.com/video?secret=hidden","https://media.myqcloud.com/transcript")));
    assertEquals(List.of(Map.of("id","file","name","video.mp4","size",70801828L,"canImport",true,"hasTranscript",true)),service.recordingFiles("record"));
    verifyNoInteractions(download);
    verify(member).requirePermission("manage_courses");
    verify(environment).check();
  }
  @Test void missingAndNegativeSizesUseMetadataWithoutExposingDownloadUrls(){
    String url="https://media.myqcloud.com/video?secret=hidden";
    when(meeting.files("record")).thenReturn(List.of(file("missing",0,url),file("negative",-1,url+"2")));
    when(download.describe(url)).thenReturn(new MediaDownload.Metadata(70801828L,"etag"));
    when(download.describe(url+"2")).thenReturn(new MediaDownload.Metadata(2_000_000_000L,"etag"));
    var rows=service.recordingFiles("record");
    assertEquals(70801828L,rows.getFirst().get("size"));
    assertEquals(2_000_000_000L,rows.get(1).get("size"));
    assertFalse(rows.toString().contains("secret"));
    verify(download).describe(url);
    verify(download).describe(url+"2");
  }
  @Test void unavailableMetadataDoesNotHideOtherFilesOrChangeImportability(){
    when(meeting.files("record")).thenReturn(List.of(file("failed",0,"https://media.myqcloud.com/failed"),file("good",0,"https://media.myqcloud.com/good"),file("no-url",-1,"")));
    when(download.describe("https://media.myqcloud.com/failed")).thenThrow(VodErrors.unavailable("meeting_download_unavailable","Unavailable"));
    when(download.describe("https://media.myqcloud.com/good")).thenReturn(new MediaDownload.Metadata(70801828L,"etag"));
    var rows=service.recordingFiles("record");
    assertEquals(3,rows.size());
    assertEquals(0L,rows.getFirst().get("size"));
    assertEquals(true,rows.getFirst().get("canImport"));
    assertEquals(70801828L,rows.get(1).get("size"));
    assertEquals(0L,rows.get(2).get("size"));
    assertEquals(false,rows.get(2).get("canImport"));
    verify(download).describe("https://media.myqcloud.com/failed");
    verify(download).describe("https://media.myqcloud.com/good");
  }
  @Test void invalidMetadataRemainsUnknown(){
    when(meeting.files("record")).thenReturn(List.of(file("file",0,"https://media.myqcloud.com/video")));
    when(download.describe("https://media.myqcloud.com/video")).thenReturn(new MediaDownload.Metadata(-1,""));
    assertEquals(0L,service.recordingFiles("record").getFirst().get("size"));
    verify(download).describe("https://media.myqcloud.com/video");
  }
  @Test void permissionFailureNeverQueriesTencent(){
    doThrow(ApiException.forbidden("forbidden","Forbidden")).when(member).requirePermission("manage_courses");
    assertThrows(ApiException.class,()->service.recordingFiles("record"));
    verifyNoInteractions(environment,meeting,download);
  }
  @Test void emptyRecordingHasNoMetadataRequests(){
    when(meeting.files("record")).thenReturn(List.of());
    assertTrue(service.recordingFiles("record").isEmpty());
    verifyNoInteractions(download);
  }
}
