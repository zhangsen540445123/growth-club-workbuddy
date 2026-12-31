package com.growthclub.media;

import com.growthclub.common.*;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/admin")
public class ContentDeletionController {
  private final ContentDeletionService service;
  public ContentDeletionController(ContentDeletionService service){this.service=service;}
  @GetMapping("/courses/{id}/delete-preview") public ApiResponse<?> coursePreview(@PathVariable long id){return ApiResponse.success(service.preview("course",String.valueOf(id)));}
  @DeleteMapping("/courses/{id}") public ApiResponse<?> course(@PathVariable long id,@RequestBody Map<String,Object> body){return ApiResponse.success(service.delete("course",String.valueOf(id),Maps.text(body.get("version"))));}
  @GetMapping("/vod/imports/{id}/delete-preview") public ApiResponse<?> taskPreview(@PathVariable String id){return ApiResponse.success(service.preview("task",id));}
  @DeleteMapping("/vod/imports/{id}") public ApiResponse<?> task(@PathVariable String id,@RequestBody Map<String,Object> body){return ApiResponse.success(service.delete("task",id,Maps.text(body.get("version"))));}
  @GetMapping("/vod/assets/{id}/delete-preview") public ApiResponse<?> assetPreview(@PathVariable String id){return ApiResponse.success(service.preview("asset",id));}
  @DeleteMapping("/vod/assets/{id}") public ApiResponse<?> asset(@PathVariable String id,@RequestBody Map<String,Object> body){return ApiResponse.success(service.delete("asset",id,Maps.text(body.get("version"))));}
  @GetMapping("/media/assets/{id}/delete-preview") public ApiResponse<?> localPreview(@PathVariable String id){return ApiResponse.success(service.preview("localAsset",id));}
  @DeleteMapping("/media/assets/{id}") public ApiResponse<?> local(@PathVariable String id,@RequestBody Map<String,Object> body){return ApiResponse.success(service.delete("localAsset",id,Maps.text(body.get("version"))));}
  @PostMapping("/media/deletions/{id}/retry") public ApiResponse<?> retry(@PathVariable String id){return ApiResponse.success(service.retry(id));}
  @GetMapping("/media/deletions") public ApiResponse<?> cleanups(){return ApiResponse.success(service.cleanupList());}
}
