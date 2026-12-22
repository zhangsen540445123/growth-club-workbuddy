package com.growthclub.storage;

import com.growthclub.common.*;
import com.growthclub.config.AppProperties;
import com.growthclub.mapper.FileBlobMapper;
import com.growthclub.mapper.FileMapper;
import com.growthclub.security.SecurityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

@Service
public class LocalStorageService implements StorageService {
  private static final Logger log = LoggerFactory.getLogger(LocalStorageService.class);
  private final AppProperties props;
  private final FileMapper files;
  private final FileBlobMapper blobs;
  private final TransactionTemplate transactions;

  public LocalStorageService(AppProperties props, FileMapper files, FileBlobMapper blobs, PlatformTransactionManager manager) {
    this.props = props; this.files = files; this.blobs = blobs;
    transactions = new TransactionTemplate(manager);
    transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  @Override public Map<String,Object> store(String ownerUserId, MultipartFile file, String visibility) {
    if (file == null || file.isEmpty()) throw ApiException.badRequest("invalid_input", "请选择要上传的文件。");
    String ct = Optional.ofNullable(file.getContentType()).orElse("");
    boolean video = ct.startsWith("video/");
    String kind = video ? "video" : "image";
    Set<String> allowed = video ? Set.of("video/mp4", "video/webm", "video/quicktime") : Set.of("image/jpeg", "image/png", "image/webp", "image/gif");
    if (!allowed.contains(ct)) throw ApiException.badRequest("invalid_input", video ? "仅支持 MP4/WebM/MOV 视频。" : "仅支持 JPG/PNG/WebP/GIF 图片。");
    long limit = video ? props.storage().maxVideoBytes() : props.storage().maxImageBytes();
    if (file.getSize() > limit) throw ApiException.badRequest("invalid_input", "上传文件超出大小限制。");
    String original = Optional.ofNullable(file.getOriginalFilename()).orElse(kind).replaceAll("[^A-Za-z0-9._-]", "_");
    if (original.length() > 120) original = original.substring(original.length() - 120);
    String key = UUID.randomUUID().toString().replace("-", "");
    String logical = "shared/" + ownerUserId + "/growth-club-workbuddy/" + key + "-" + original;
    resolve(logical);
    Path staged = null;
    try {
      Path staging = resolve(".staging");
      Files.createDirectories(staging);
      staged = Files.createTempFile(staging, "upload-", ".part");
      MessageDigest digest = sha256();
      long size = 0;
      try (InputStream in = file.getInputStream(); OutputStream out = Files.newOutputStream(staged)) {
        byte[] buffer = new byte[64 * 1024];
        int n;
        while ((n = in.read(buffer)) != -1) {
          size += n;
          if (size > limit) throw ApiException.badRequest("invalid_input", "上传文件超出大小限制。");
          digest.update(buffer, 0, n);
          out.write(buffer, 0, n);
        }
      }
      if (size == 0) throw ApiException.badRequest("invalid_input", "请选择要上传的文件。");
      String hash = HexFormat.of().formatHex(digest.digest());
      long bytes = size;
      Path source = staged;
      Map<String,Object> row = Maps.map("ownerUserId", ownerUserId, "kind", kind, "originalName", original,
          "contentType", ct, "sizeBytes", size, "storagePath", logical, "accessKey", key,
          "visibility", "public".equals(visibility) ? "public" : "private");
      // The database lock also serializes publishers across application instances.
      transactions.executeWithoutResult(status -> {
        var actor=SecurityUtils.currentOrNull();
        if(actor!=null&&actor.isMemberAccount()&&files.lockActiveOwner(ownerUserId)==null)
          throw ApiException.forbidden("membership_required","会员身份已变化，请重新登录后上传。");
        String physical = "blobs/" + hash.substring(0, 2) + "/" + hash + "-" + bytes;
        blobs.ensure(hash, bytes, physical);
        Map<String,Object> blob = Objects.requireNonNull(blobs.lock(hash, bytes));
        Path target = resolve(Maps.text(blob.get("storagePath")));
        try {
          if (!matches(target, hash, bytes)) {
            Files.createDirectories(target.getParent());
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
          }
        } catch (IOException e) { throw new IllegalStateException("文件保存失败", e); }
        row.put("blobId", blob.get("id"));
        files.insert(row);
      });
      log.info("file_upload_completed fileId={} bytes={} kind={}", row.get("id"), bytes, kind);
      return Maps.map("ok", true, "id", row.get("id"), "path", logical, "key", key,
          "url", FileUrls.publicUrl(props.storage().publicBaseUrl(), key), "kind", kind, "contentType", ct, "size", size);
    } catch (IOException e) { throw new IllegalStateException("文件保存失败", e); }
    finally {
      if (staged != null) try { Files.deleteIfExists(staged); }
      catch (IOException e) { log.warn("file_staging_cleanup_failed type={}", e.getClass().getSimpleName()); }
    }
  }

  private static MessageDigest sha256() {
    try { return MessageDigest.getInstance("SHA-256"); }
    catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }

  private boolean matches(Path path, String hash, long size) throws IOException {
    if (!Files.isRegularFile(path) || Files.size(path) != size) return false;
    MessageDigest digest = sha256();
    try (InputStream in = new DigestInputStream(Files.newInputStream(path), digest)) { in.transferTo(OutputStream.nullOutputStream()); }
    return hash.equals(HexFormat.of().formatHex(digest.digest()));
  }

  private Path resolve(String path) {
    if (path == null || path.isBlank()) throw ApiException.notFound("not_found", "文件不存在。");
    Path root = Paths.get(props.storage().uploadPath()).toAbsolutePath().normalize();
    Path target = root.resolve(path).normalize();
    if (!target.startsWith(root) || target.equals(root)) throw ApiException.forbidden("forbidden", "禁止访问该文件。");
    return target;
  }

  @Override public Resource load(Map<String,Object> row) {
    String path = Maps.string(row.get(row.get("blobId") == null ? "storagePath" : "physicalPath"));
    Path target = resolve(path);
    if (!Files.isRegularFile(target) || !Files.isReadable(target)) throw ApiException.notFound("not_found", "文件不存在。");
    return new FileSystemResource(target);
  }

  @Override public void delete(String storagePath) {
    throw new UnsupportedOperationException("Shared files require reference-aware cleanup; direct deletion is disabled.");
  }
}
