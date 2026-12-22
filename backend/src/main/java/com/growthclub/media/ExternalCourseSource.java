package com.growthclub.media;

import org.springframework.stereotype.Component;

@Component
public class ExternalCourseSource implements CourseSourceResolver {
  public String sourceType(){return "EXTERNAL";}
  public Source resolve(String url,String assetId,boolean published){
    if(assetId!=null&&!assetId.isBlank())throw MediaUploads.invalid("链接来源不能同时关联上传视频。");
    String value=CourseMedia.externalUrl(url);
    if(published&&value.isBlank())throw MediaUploads.invalid("发布前请配置课程视频。");
    return new Source(value,null);
  }
}
