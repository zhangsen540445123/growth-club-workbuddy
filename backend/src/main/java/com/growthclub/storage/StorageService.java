package com.growthclub.storage;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;
import java.util.Map;

public interface StorageService {
  Map<String,Object> store(String ownerUserId, MultipartFile file, String visibility);
  Resource load(Map<String,Object> fileRow);
  void delete(String storagePath);
}
