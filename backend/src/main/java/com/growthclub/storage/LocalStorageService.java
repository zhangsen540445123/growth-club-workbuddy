package com.growthclub.storage;

import com.growthclub.common.*;
import com.growthclub.config.AppProperties;
import com.growthclub.mapper.FileMapper;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.nio.file.*;
import java.time.*;
import java.util.*;

@Service
public class LocalStorageService implements StorageService {
  private final AppProperties props; private final FileMapper files;
  public LocalStorageService(AppProperties props, FileMapper files) { this.props=props; this.files=files; }
  @Override public Map<String,Object> store(String ownerUserId, MultipartFile file, String visibility) {
    if (file==null || file.isEmpty()) throw ApiException.badRequest("invalid_input","请选择要上传的文件。");
    String ct=Optional.ofNullable(file.getContentType()).orElse("");
    String kind=ct.startsWith("video/")?"video":"image";
    String orig=Optional.ofNullable(file.getOriginalFilename()).orElse(kind).replaceAll("[^A-Za-z0-9._-]","_");
    if (orig.length()>120) orig=orig.substring(orig.length()-120);
    if ("image".equals(kind)) {
      if (!Set.of("image/jpeg","image/png","image/webp","image/gif").contains(ct)) throw ApiException.badRequest("invalid_input","仅支持 JPG/PNG/WebP/GIF 图片。");
      if (file.getSize()>props.storage().maxImageBytes()) throw ApiException.badRequest("invalid_input","图片不能超过 2MB。");
    } else {
      if (!Set.of("video/mp4","video/webm","video/quicktime").contains(ct)) throw ApiException.badRequest("invalid_input","仅支持 MP4/WebM/MOV 视频。");
      if (file.getSize()>props.storage().maxVideoBytes()) throw ApiException.badRequest("invalid_input","视频不能超过 100MB。");
    }
    String key=UUID.randomUUID().toString().replace("-","");
    String logical="shared/"+ownerUserId+"/growth-club-workbuddy/"+key+"-"+orig;
    Path root=Paths.get(props.storage().uploadPath()).toAbsolutePath().normalize();
    Path target=root.resolve(logical).normalize();
    if (!target.startsWith(root)) throw ApiException.badRequest("invalid_input","无效的文件路径。");
    try { Files.createDirectories(target.getParent()); file.transferTo(target); }
    catch (Exception e) { throw new IllegalStateException("文件保存失败",e); }
    Map<String,Object> row=Maps.map("ownerUserId",ownerUserId,"kind",kind,"originalName",orig,"contentType",ct,"sizeBytes",file.getSize(),"storagePath",logical,"accessKey",key,"visibility",("public".equals(visibility)?"public":"private"));
    try { files.insert(row); }
    catch (Exception e) { try { Files.deleteIfExists(target); } catch (Exception ignored) {} throw e; }
    String base=Optional.ofNullable(props.storage().publicBaseUrl()).orElse("").replaceAll("/$","");
    String url=(base.isEmpty()?"":base)+"/files/public/"+key;
    return Maps.map("ok",true,"id",row.get("id"),"path",logical,"key",key,"url",url,"kind",kind,"contentType",ct,"size",file.getSize());
  }
  @Override public Resource load(Map<String,Object> row) {
    Path root=Paths.get(props.storage().uploadPath()).toAbsolutePath().normalize(); Path target=root.resolve(String.valueOf(row.get("storagePath"))).normalize();
    if (!target.startsWith(root)) throw ApiException.forbidden("forbidden","禁止访问该文件。");
    return new FileSystemResource(target);
  }
  @Override public void delete(String storagePath) {
    try { Path root=Paths.get(props.storage().uploadPath()).toAbsolutePath().normalize(); Path target=root.resolve(storagePath).normalize(); if (target.startsWith(root)) Files.deleteIfExists(target); } catch(Exception ignored){}
  }
}
