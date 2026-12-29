package com.growthclub.publiccontent;

import com.growthclub.common.*;
import com.growthclub.storage.StorageService;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.Map;

@RestController
public class PublicContentController {
  private final PublicContentService service;
  private final StorageService storage;
  public PublicContentController(PublicContentService service,StorageService storage){this.service=service;this.storage=storage;}
  @GetMapping("/public/contents")
  public ApiResponse<Map<String,Object>> list(@RequestParam(required=false) String type,@RequestParam(required=false) String q,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size){return ApiResponse.success(service.list(false,type,q,page,size));}
  @GetMapping("/public/contents/{id}")
  public ApiResponse<Map<String,Object>> detail(@PathVariable long id){return ApiResponse.success(service.detail(id,false));}
  @GetMapping("/admin/public-contents")
  public ApiResponse<Map<String,Object>> adminList(@RequestParam(required=false) String type,@RequestParam(required=false) String q,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size){return ApiResponse.success(service.list(true,type,q,page,size));}
  @GetMapping({"/admin/public-contents/{id}","/admin/public-contents/{id}/preview"})
  public ApiResponse<Map<String,Object>> adminDetail(@PathVariable long id){return ApiResponse.success(service.detail(id,true));}
  @PostMapping("/admin/public-contents")
  public ApiResponse<Map<String,Object>> create(@RequestBody Map<String,Object> body){return ApiResponse.success(service.save(null,body));}
  @PutMapping("/admin/public-contents/{id}")
  public ApiResponse<Map<String,Object>> save(@PathVariable long id,@RequestBody Map<String,Object> body){return ApiResponse.success(service.save(id,body));}
  @PostMapping("/admin/public-contents/{id}/publish")
  public ApiResponse<Map<String,Object>> publish(@PathVariable long id,@RequestBody Map<String,Object> body){return ApiResponse.success(service.publish(id,body.get("revision"),true));}
  @PostMapping("/admin/public-contents/{id}/unpublish")
  public ApiResponse<Map<String,Object>> unpublish(@PathVariable long id,@RequestBody Map<String,Object> body){return ApiResponse.success(service.publish(id,body.get("revision"),false));}
  @PostMapping("/admin/public-contents/images")
  public ApiResponse<Map<String,Object>> upload(@RequestParam("file") MultipartFile file){return ApiResponse.success(service.upload(file));}
  @GetMapping("/admin/public-contents/images/{imageId}")
  public ResponseEntity<Resource> adminImage(@PathVariable long imageId){return image(imageId,null);}
  @GetMapping("/public/contents/{id}/images/{imageId}")
  public ResponseEntity<Resource> publicImage(@PathVariable long id,@PathVariable long imageId){return image(imageId,id);}
  private ResponseEntity<Resource> image(long imageId,Long contentId){var row=service.image(imageId,contentId);return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store").header("X-Content-Type-Options","nosniff").contentType(MediaType.parseMediaType(Maps.text(row.get("contentType")))).body(storage.load(row));}
}
