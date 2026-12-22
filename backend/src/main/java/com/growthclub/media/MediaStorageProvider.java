package com.growthclub.media;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

public interface MediaStorageProvider {
  String locationId();
  InputStream open(String objectKey) throws IOException;
  long size(String objectKey) throws IOException;
  boolean readable(String objectKey);
  void publish(Path source, String objectKey) throws IOException;
  String internalRedirect(String objectKey);
}
