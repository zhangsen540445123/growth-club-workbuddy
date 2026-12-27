package com.growthclub.appearance;

import com.growthclub.common.ApiResponse;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.time.Duration;
import java.util.*;

@RestController
public class AppearanceController {
  private final AppearanceService themes;
  private final ThemeResources resources;
  public AppearanceController(AppearanceService themes,ThemeResources resources){this.themes=themes;this.resources=resources;}
  @GetMapping("/appearance/active") public ResponseEntity<ApiResponse<Map<String,Object>>> active(@RequestHeader(value="If-None-Match",required=false) String match) {
    var data=themes.active();String etag="\"appearance-"+data.get("version")+"\"";
    if(etag.equals(match))return ResponseEntity.status(304).eTag(etag).cacheControl(CacheControl.noCache()).build();
    return ResponseEntity.ok().eTag(etag).cacheControl(CacheControl.noCache()).body(ApiResponse.success(data));
  }
  @GetMapping("/appearance/builtin/{preset}/{slot}.png") public ResponseEntity<byte[]> builtin(@PathVariable String preset,@PathVariable String slot){return png(resources.builtin(preset,slot));}
  @GetMapping("/appearance/icons/{colors}.png") public ResponseEntity<byte[]> icons(@PathVariable String colors){return png(resources.icons(Arrays.asList(colors.split("-",-1))));}
  private ResponseEntity<byte[]> png(byte[] bytes){return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofDays(30))).contentType(MediaType.IMAGE_PNG).body(bytes);}
  @GetMapping("/admin/appearance/themes") public ApiResponse<Map<String,Object>> list(){return ApiResponse.success(themes.list());}
  @PostMapping("/admin/appearance/themes") public ApiResponse<Map<String,Object>> create(@RequestBody Map<String,Object> body){return ApiResponse.success(themes.create(body));}
  @GetMapping("/admin/appearance/themes/{id}") public ApiResponse<Map<String,Object>> detail(@PathVariable String id){return ApiResponse.success(themes.detail(id));}
  @PutMapping("/admin/appearance/themes/{id}") public ApiResponse<Map<String,Object>> save(@PathVariable String id,@RequestBody Map<String,Object> body){return ApiResponse.success(themes.save(id,body));}
  @DeleteMapping("/admin/appearance/themes/{id}") public ApiResponse<Map<String,Object>> delete(@PathVariable String id,@RequestParam long revision){return ApiResponse.success(themes.delete(id,revision));}
  @PostMapping("/admin/appearance/themes/{id}/images") public ApiResponse<Map<String,Object>> upload(@PathVariable String id,@RequestParam long revision,@RequestParam String slot,@RequestParam MultipartFile file){return ApiResponse.success(themes.upload(id,revision,slot,file));}
  @PostMapping("/admin/appearance/themes/import-preview") public ApiResponse<Map<String,Object>> inspect(@RequestParam MultipartFile file){return ApiResponse.success(themes.inspect(file));}
  @PostMapping("/admin/appearance/themes/import") public ApiResponse<Map<String,Object>> importZip(@RequestParam MultipartFile file){return ApiResponse.success(themes.importZip(file));}
  @GetMapping("/admin/appearance/themes/{id}/export") public ResponseEntity<byte[]> export(@PathVariable String id){return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip")).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"growth-club-theme.zip\"").body(themes.exportZip(id));}
  @PostMapping("/admin/appearance/themes/{id}/preview") public ApiResponse<Map<String,Object>> preview(@PathVariable String id,@RequestBody Map<String,Object> body){Object value=body.get("revision");if(!(value instanceof Number n))throw AppearanceContract.invalid("revision","缺少版本号。");return ApiResponse.success(themes.preview(id,n.longValue()));}
  @PostMapping("/admin/appearance/themes/{id}/activate") public ApiResponse<Map<String,Object>> activate(@PathVariable String id,@RequestBody Map<String,Object> body){return ApiResponse.success(themes.activate(id,body));}
  @PostMapping("/admin/appearance/themes/{id}/publish") public ApiResponse<Map<String,Object>> publish(@PathVariable String id,@RequestBody Map<String,Object> body){return ApiResponse.success(themes.publish(id,body));}
}
