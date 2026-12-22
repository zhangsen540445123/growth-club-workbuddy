package com.growthclub.media;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MediaProbeTest {
  final ObjectMapper json=new ObjectMapper();
  final MediaProbe probe=new MediaProbe(new MediaProperties(),json);
  String document(String brand,String streams){return "{\"format\":{\"format_name\":\"mov,mp4,m4a,3gp,3g2,mj2\",\"duration\":12.5,\"tags\":{\"major_brand\":\""+brand+"\"}},\"streams\":["+streams+"]}";}
  final String video="{\"codec_type\":\"video\",\"codec_name\":\"h264\",\"width\":1280,\"height\":720}";
  @Test void acceptsCompatibleMp4WithOrWithoutAac()throws Exception{
    assertNull(probe.validate(json.readTree(document("isom",video))).audioCodec());
    assertEquals("aac",probe.validate(json.readTree(document("mp42",video+",{\"codec_type\":\"audio\",\"codec_name\":\"aac\"}"))).audioCodec());
  }
  @Test void rejectsOtherContainersCodecsAndMissingVideo()throws Exception{
    for(String value:new String[]{document("qt  ",video),document("isom",video.replace("h264","hevc")),document("isom","{\"codec_type\":\"audio\",\"codec_name\":\"aac\"}"),document("isom",video+",{\"codec_type\":\"audio\",\"codec_name\":\"mp3\"}")}){
      var node=json.readTree(value);assertThrows(ApiException.class,()->probe.validate(node));
    }
  }
}
