package com.growthclub.vod;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="GCW_VOD_LIVE",matches="true")
class VodCloudLiveTest {
  @Test void missingReferenceCanStartANewImport(){
    var props=new VodProperties(true,"test","cn-shanghai","app-1000000",System.getenv("VOD_ACCESS_KEY_ID"),System.getenv("VOD_ACCESS_KEY_SECRET"),System.getenv("VOD_CATEGORY_ID"),System.getenv("VOD_TEMPLATE_GROUP_ID"),"oss",120,"","",21474836480L,7,false);
    var cloud=new AliyunVodCloud(props,new ObjectMapper());assertTrue(cloud.info("","growth-test-missing-"+UUID.randomUUID()).isEmpty());
  }
  @Test void uploadToTestCategoryAndVerifyBothRenditions()throws Exception{
    String category=System.getenv("VOD_CATEGORY_ID"),template=System.getenv("VOD_TEMPLATE_GROUP_ID");
    var props=new VodProperties(true,"test","cn-shanghai","app-1000000",System.getenv("VOD_ACCESS_KEY_ID"),System.getenv("VOD_ACCESS_KEY_SECRET"),category,template,"oss",120,"","",21474836480L,7,false);
    var cloud=new AliyunVodCloud(props,new ObjectMapper());cloud.verifyConfiguration();
    Path video=Path.of(System.getenv("GCW_VOD_TEST_VIDEO"));long size=Files.size(video);
    assertTrue(size>0&&size<20971520,"Live fixture must be limited to 20 MiB");
    String reference="growth-test-"+UUID.randomUUID();
    var ticket=cloud.create(reference,"local-acceptance",size);assertFalse(ticket.videoId.isBlank());
    String upload=cloud.begin(ticket);var parts=new ArrayList<VodCloud.Part>();
    for(int n=1;(n-1)*8388608L<size;n++){
      parts.add(cloud.upload(ticket,upload,n,video,(n-1)*8388608L,Math.min(8388608L,size-(n-1)*8388608L)));
      ticket=cloud.refresh(ticket.videoId);assertEquals(n,cloud.parts(ticket,upload).size());
    }
    cloud.complete(ticket,upload,parts);
    long deadline=System.nanoTime()+Duration.ofMinutes(8).toNanos();List<VodCloud.Variant> variants=List.of();
    while(System.nanoTime()<deadline){
      var info=cloud.info(ticket.videoId,null);assertEquals(reference,info.path("ReferenceId").asText());assertEquals(category,info.path("CateId").asText());
      if("Normal".equals(info.path("Status").asText())){variants=cloud.playback(ticket.videoId);if(variants.stream().map(VodCloud.Variant::format).collect(java.util.stream.Collectors.toSet()).containsAll(Set.of("mp4","m3u8")))break;}
      Thread.sleep(5000);
    }
    assertEquals(2,variants.size());var download=new MediaDownload();for(var variant:variants)download.probe(variant.url());
    Files.writeString(Path.of(System.getenv("GCW_VOD_LIVE_REPORT")),new ObjectMapper().writeValueAsString(Map.of("videoId",ticket.videoId,"referenceId",reference,"size",size,"parts",parts.size(),"categoryId",category,"formats",variants.stream().map(VodCloud.Variant::format).toList(),"passed",true)));
  }
}
