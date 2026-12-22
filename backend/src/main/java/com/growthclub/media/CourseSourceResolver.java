package com.growthclub.media;

public interface CourseSourceResolver {
  String sourceType();
  Source resolve(String url,String assetId,boolean published);
  record Source(String externalUrl,String assetId) {}
}
