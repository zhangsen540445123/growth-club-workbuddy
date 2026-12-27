package com.growthclub.media;

import com.growthclub.common.ApiException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LocalMediaDiskTest {
  @TempDir Path root;

  private LocalMediaDisk disk(boolean separate) throws Exception {
    Files.writeString(root.resolve(".volume-id"), "system-media\n");
    var config = new MediaProperties.Location();
    config.setRoot(root.toString());
    config.setVolumeId("system-media");
    config.setRequireSeparateFilesystem(separate);
    return new LocalMediaDisk("local-media", config);
  }

  @Test void systemDiskModeAcceptsSameFilesystemAndPreservesPublishedBytes() throws Exception {
    var disk = disk(false);
    disk.checkVolume(true);
    Path input = root.resolve("input.part");
    Files.writeString(input, "video-bytes");
    disk.publish(input, "blobs/sha256/ab/cd/content-11");
    try (var stream = disk.open("blobs/sha256/ab/cd/content-11")) {
      assertEquals("video-bytes", new String(stream.readAllBytes()));
    }
    assertFalse(Files.exists(input));
  }

  @Test void systemDiskModeStillRejectsMissingOrWrongIdentity() throws Exception {
    var disk = disk(false);
    Files.writeString(root.resolve(".volume-id"), "other");
    assertEquals(503, assertThrows(ApiException.class, () -> disk.checkVolume(true)).getStatus());
    Files.delete(root.resolve(".volume-id"));
    assertThrows(ApiException.class, () -> disk.checkVolume(false));
  }

  @Test void separateModeStillRejectsRootFilesystemOutsideContainer() throws Exception {
    var disk = disk(true);
    assumeTrue(Files.getFileStore(root).equals(Files.getFileStore(root.getRoot())));
    assertThrows(ApiException.class, () -> disk.checkVolume(true));
  }
}
