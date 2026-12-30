package com.growthclub.vod;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="GCW_MEETING_LIVE",matches="true")
class MeetingCloudLiveTest {
  @Test void listAndReadRecordingMetadataAndInternalText()throws Exception{
    if(System.getenv("GCW_MEETING_PROXY")!=null)java.net.ProxySelector.setDefault(java.net.ProxySelector.of(new java.net.InetSocketAddress("127.0.0.1",Integer.parseInt(System.getenv("GCW_MEETING_PROXY")))));
    var json=new ObjectMapper();
    var gateway=new TencentMeetingGateway(new MeetingProperties(System.getenv("MEETING_APP_ID"),System.getenv("MEETING_SDK_ID"),System.getenv("MEETING_SECRET_ID"),System.getenv("MEETING_SECRET_KEY"),System.getenv("MEETING_OPERATOR_ID")),json);
    long end=Instant.now().getEpochSecond();var result=gateway.list(end-30*86400L,end,1);
    var rows=(List<Map<String,Object>>)result.get("items");assertFalse(rows.isEmpty(),"At least one recent recording is needed for the live fixture");
    List<MeetingGateway.RecordingFile> files=List.of();String record="";
    for(var row:rows){record=String.valueOf(row.get("id"));files=gateway.files(record);if(!files.isEmpty())break;}
    assertFalse(files.isEmpty(),"No downloadable MP4 in the first page");
    var file=files.getFirst();var download=new MediaDownload();var metadata=download.describe(file.url());assertTrue(metadata.size()>0);
    int textBytes=0;if(!file.transcriptUrl().isBlank())textBytes=download.text(file.transcriptUrl(),10485760).length;
    Files.writeString(Path.of(System.getenv("GCW_MEETING_LIVE_REPORT")),json.writeValueAsString(Map.of("passed",true,"recordCount",rows.size(),"recordId",record,"fileCount",files.size(),"size",metadata.size(),"transcriptBytes",textBytes)));
  }
}
