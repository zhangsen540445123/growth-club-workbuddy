package com.growthclub.storage;

import com.growthclub.common.*;
import com.growthclub.mapper.FileMapper;
import com.growthclub.security.SecurityUtils;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.Map;

@RestController
@RequestMapping("/files")
public class FileController {
  private final StorageService storage; private final FileMapper files;
  public FileController(StorageService storage, FileMapper files) { this.storage=storage; this.files=files; }
  @PostMapping("/upload") public ApiResponse<Map<String,Object>> upload(@RequestParam("file") MultipartFile file,@RequestParam(defaultValue="public") String visibility) {
    return ApiResponse.success(storage.store(SecurityUtils.userId(),file,visibility));
  }
  @GetMapping("/public/{key}") public ResponseEntity<Resource> publicFile(@PathVariable String key) { return serve(key, true); }
  @GetMapping("/{key}") public ResponseEntity<Resource> file(@PathVariable String key) { return serve(key, false); }
  private ResponseEntity<Resource> serve(String key, boolean publicRoute) {
    Map<String,Object> row=files.findByAccessKey(key); if (row==null) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    boolean isPublic="public".equals(row.get("visibility"));
    boolean themeImage=isPublic&&files.countThemeImage(Maps.longValue(row.get("id")))>0;
    if(isPublic&&!themeImage&&SecurityUtils.currentOrNull()==null)throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    if ("course".equals(row.get("visibility")) || (!isPublic && (publicRoute || !String.valueOf(row.get("ownerUserId")).equals(SecurityUtils.userId()))))
      throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    Resource r=storage.load(row);
    return ResponseEntity.ok().contentType(MediaType.parseMediaType(Maps.keep(row.get("contentType"),"application/octet-stream"))).header(HttpHeaders.CACHE_CONTROL,themeImage?"public, max-age=31536000, immutable":"private, no-store").body(r);
  }
}
