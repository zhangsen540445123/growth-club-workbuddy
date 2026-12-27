package com.growthclub.media;

import com.growthclub.common.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;

public final class LocalMediaDisk implements MediaStorageProvider {
  private final String id;
  private final Path root;
  private final MediaProperties.Location config;
  public LocalMediaDisk(String id, MediaProperties.Location config) {
    this.id = id; this.config = config;
    root = Path.of(config.getRoot()).toAbsolutePath().normalize();
  }
  @Override public String locationId() { return id; }
  public Path root() { return root; }
  public void checkVolume(boolean write) {
    try {
      if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(root)) throw new IOException();
      if (config.getVolumeId() != null) {
        if (config.getVolumeId().isBlank() || !Files.readString(root.resolve(".volume-id")).trim().equals(config.getVolumeId())) throw new IOException();
      }
      if (config.isRequireSeparateFilesystem() && Files.getFileStore(root).equals(Files.getFileStore(root.getRoot()))) throw new IOException();
      if (!Files.isReadable(root) || (write && (!Files.isWritable(root) || Files.getFileStore(root).isReadOnly()))) throw new IOException();
    } catch (IOException e) { throw new ApiException(503, "media_mount_unavailable", "视频存储目录不可用，已暂停文件读写，请联系管理员。"); }
  }
  public Path resolve(String key) {
    if (key == null || key.isBlank() || key.contains("\\") || key.indexOf('\0') >= 0) throw new IllegalArgumentException("Invalid object key");
    Path value = root.resolve(key).normalize();
    if (Path.of(key).isAbsolute() || !value.startsWith(root) || value.equals(root)) throw new IllegalArgumentException("Invalid object key");
    for (Path p = value; p != null && p.startsWith(root); p = p.getParent()) {
      if (Files.isSymbolicLink(p)) throw new IllegalArgumentException("Symlinks are not allowed in media paths");
    }
    return value;
  }
  @Override public InputStream open(String key) throws IOException { checkVolume(false); return Files.newInputStream(resolve(key)); }
  @Override public long size(String key) throws IOException { checkVolume(false); return Files.size(resolve(key)); }
  @Override public boolean readable(String key) { checkVolume(false); return Files.isRegularFile(resolve(key)) && Files.isReadable(resolve(key)); }
  @Override public void publish(Path source, String key) throws IOException {
    checkVolume(true); Path target = resolve(key);
    Files.createDirectories(target.getParent());
    if (!Files.getFileStore(source).equals(Files.getFileStore(target.getParent())))
      throw new IOException("Publication must stay on the same filesystem");
    Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
  }
  @Override public String internalRedirect(String key) {
    resolve(key);
    if (!key.matches("blobs/[a-zA-Z0-9/_-]+")) throw new IllegalArgumentException("Only finalized blobs can be delivered");
    return config.getInternalPrefix() + key.substring("blobs/".length());
  }
}
