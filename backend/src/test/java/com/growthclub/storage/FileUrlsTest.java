package com.growthclub.storage;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FileUrlsTest {
  @Test void acceptsExistingAndRecommendedConfigurations() {
    for(String base:new String[]{"https://example.test","https://example.test/","https://example.test/api","https://example.test/api/","https://example.test/api/files/"})
      assertEquals("https://example.test/api/files/public/key",FileUrls.publicUrl(base,"key"));
    assertEquals("/api/files/public/key",FileUrls.publicUrl(null,"key"));
    assertEquals("/api/files/public/key",FileUrls.publicUrl("","key"));
  }
}
