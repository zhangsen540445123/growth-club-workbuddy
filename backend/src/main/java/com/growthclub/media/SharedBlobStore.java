package com.growthclub.media;

import com.growthclub.common.Maps;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.Map;
import java.util.function.Function;

@Service
public class SharedBlobStore {
  private final JdbcTemplate jdbc;
  private final DatabaseMutex mutex;
  private final StorageLocations locations;
  private final TransactionTemplate tx;
  public SharedBlobStore(JdbcTemplate jdbc, DatabaseMutex mutex, StorageLocations locations, PlatformTransactionManager manager) {
    this.jdbc = jdbc; this.mutex = mutex; this.locations = locations;
    tx = new TransactionTemplate(manager); tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }
  public <T> T publish(Path source, String hash, long size, String preferredLocation, Runnable heartbeat, Function<Map<String,Object>,T> register) {
    try (var lock = mutex.acquire("blob:" + hash, 30)) {
      String objectKey = "blobs/sha256/" + hash.substring(0,2) + "/" + hash.substring(2,4) + "/" + hash + "-" + size;
      var existing = jdbc.queryForList("SELECT id,storage_path AS objectKey,storage_location_id AS locationId FROM gcw_file_blobs WHERE sha256=? AND size_bytes=?",hash,size);
      Map<String,Object> blob = existing.isEmpty() ? Maps.map("objectKey",objectKey,"locationId",preferredLocation) : existing.getFirst();
      var provider = locations.get(Maps.text(blob.get("locationId")));
      String key = Maps.text(blob.get("objectKey"));
      heartbeat.run();
      boolean equal = equalBytes(provider,key,source,size,() -> { lock.check(); heartbeat.run(); });
      if (!equal) {
        // A repaired entity stays at its original location; default changes never move existing data.
        Path publishSource = source;
        Path copy = null;
        try {
          if (provider instanceof LocalMediaDisk disk && !Files.getFileStore(source).equals(Files.getFileStore(disk.root()))) {
            disk.checkVolume(true);
            Path staging = disk.resolve(".staging"); Files.createDirectories(staging);
            copy = Files.createTempFile(staging,"repair-",".part");
            try (var in = Files.newInputStream(source); var out = Files.newOutputStream(copy)) {
              byte[] buffer = new byte[65536]; int count; long tick = System.nanoTime();
              while ((count = in.read(buffer)) != -1) {
                out.write(buffer,0,count);
                if (System.nanoTime()-tick > 1_000_000_000L) { heartbeat.run(); lock.check(); tick=System.nanoTime(); }
              }
            }
            publishSource = copy;
          }
          heartbeat.run(); lock.check(); provider.publish(publishSource,key);
        } finally { if (copy != null) Files.deleteIfExists(copy); }
      }
      heartbeat.run(); lock.check();
      return tx.execute(status -> {
        jdbc.update("INSERT INTO gcw_file_blobs(sha256,size_bytes,storage_path,storage_location_id) VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE id=id",hash,size,key,blob.get("locationId"));
        var ready=jdbc.queryForMap("SELECT id,storage_path AS objectKey,storage_location_id AS locationId FROM gcw_file_blobs WHERE sha256=? AND size_bytes=? FOR UPDATE",hash,size);
        if(!key.equals(ready.get("objectKey"))||!blob.get("locationId").equals(ready.get("locationId")))throw new IllegalStateException("Blob location changed during publication");
        return register.apply(ready);
      });
    } catch (IOException e) { throw new IllegalStateException("文件保存失败",e); }
  }
  private boolean equalBytes(MediaStorageProvider provider, String key, Path source, long size, Runnable heartbeat) throws IOException {
    if (!provider.readable(key) || provider.size(key) != size) return false;
    try (InputStream a = provider.open(key); InputStream b = Files.newInputStream(source)) {
      byte[] left = new byte[65536], right = new byte[65536]; long tick = System.nanoTime();
      int n;
      while ((n = a.readNBytes(left,0,left.length)) > 0) {
        if (b.readNBytes(right,0,n) != n || !java.util.Arrays.equals(left,0,n,right,0,n)) return false;
        if (System.nanoTime()-tick > 1_000_000_000L) { heartbeat.run(); tick=System.nanoTime(); }
      }
      return b.read() == -1;
    }
  }
}
