package com.growthclub.media;

import com.growthclub.common.ApiException;
import com.growthclub.config.AppProperties;
import org.springframework.stereotype.Component;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class StorageLocations {
  private final Map<String, MediaStorageProvider> providers = new LinkedHashMap<>();
  public StorageLocations(AppProperties app, MediaProperties media) {
    var legacy = new MediaProperties.Location();
    legacy.setRoot(app.storage().uploadPath()); legacy.setRequireSeparateFilesystem(false); legacy.setInternalPrefix("/_media/legacy/");
    providers.put("legacy-upload", new LocalMediaDisk("legacy-upload", legacy));
    media.getLocations().forEach((id, config) -> {
      if (!id.matches("[a-zA-Z0-9_-]{1,64}") || "legacy-upload".equals(id)) throw new IllegalArgumentException("Invalid storage location ID");
      if (!"local".equals(config.getProvider())) throw new IllegalArgumentException("Storage provider not installed: " + config.getProvider());
      if (config.getRoot() == null || !config.getInternalPrefix().matches("/_media/[a-zA-Z0-9_-]+/")) throw new IllegalArgumentException("Invalid local storage configuration");
      providers.put(id, new LocalMediaDisk(id, config));
    });
  }
  public MediaStorageProvider get(String id) {
    var provider = providers.get(id);
    if (provider == null) throw new ApiException(503, "media_location_unavailable", "视频存储位置未配置，请联系管理员。");
    return provider;
  }
  public LocalMediaDisk local(String id) {
    if (get(id) instanceof LocalMediaDisk disk) return disk;
    throw new ApiException(503, "media_upload_unavailable", "当前存储位置不支持分片上传。");
  }
}
