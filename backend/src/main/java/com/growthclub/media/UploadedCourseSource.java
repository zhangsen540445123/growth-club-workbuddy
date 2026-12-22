package com.growthclub.media;

import org.springframework.stereotype.Component;

@Component
public class UploadedCourseSource implements CourseSourceResolver {
  public String sourceType(){return "UPLOAD";}
  public Source resolve(String url,String assetId,boolean published){
    if(url!=null&&!url.isBlank())throw MediaUploads.invalid("上传来源不能同时配置外部链接。");
    String id=assetId==null||assetId.isBlank()?null:MediaUploads.id(assetId);
    if(published&&id==null)throw MediaUploads.invalid("发布前请选择已就绪的视频。");
    return new Source(null,id);
  }
}
