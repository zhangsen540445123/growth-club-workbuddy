package com.growthclub.vod;

import java.util.List;
import java.util.Map;

public interface MeetingGateway {
  record RecordingFile(String id,String name,long size,String url,String transcriptUrl) {
    @Override public String toString(){return "RecordingFile[id="+id+",size="+size+"]";}
  }
  Map<String,Object> list(long start,long end,int page);
  List<RecordingFile> files(String recordId);
}
