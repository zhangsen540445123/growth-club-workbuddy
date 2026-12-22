package com.growthclub.media;

import java.util.Map;

public interface MediaDeliveryResolver {
  boolean supports(MediaStorageProvider provider);
  Map<String,String> resolve(MediaStorageProvider provider,String objectKey);
}
