package com.growthclub.media;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

public interface MediaUploadCoordinator {
  Map<String,Object> create(String owner, Map<String,Object> input);
  List<Map<String,Object>> list(String owner);
  Map<String,Object> get(String owner, String session);
  Map<String,Object> put(String owner, String session, int index, long contentLength, String hash, InputStream input);
  Map<String,Object> complete(String owner, String session);
  Map<String,Object> cancel(String owner, String session);
}
