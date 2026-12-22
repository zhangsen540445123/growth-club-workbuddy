package com.growthclub.media;

import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class InternalMediaDelivery implements MediaDeliveryResolver {
  public boolean supports(MediaStorageProvider provider){return provider instanceof LocalMediaDisk;}
  public Map<String,String> resolve(MediaStorageProvider provider,String key){return Map.of("X-Accel-Redirect",provider.internalRedirect(key));}
}
