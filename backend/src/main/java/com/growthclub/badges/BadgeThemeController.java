package com.growthclub.badges;

import com.growthclub.common.ApiResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.Map;

@RestController
@RequestMapping("/admin/badge-themes")
public class BadgeThemeController {
  private final BadgeThemeService themes;
  public BadgeThemeController(BadgeThemeService themes){this.themes=themes;}
  @GetMapping public ApiResponse<Map<String,Object>> list(){return ApiResponse.success(themes.list());}
  @PostMapping public ApiResponse<Map<String,Object>> create(@RequestBody Map<String,Object> payload){return ApiResponse.success(themes.create(payload));}
  @GetMapping("/{id}") public ApiResponse<Map<String,Object>> detail(@PathVariable String id){return ApiResponse.success(themes.detail(id));}
  @PutMapping("/{id}") public ApiResponse<Map<String,Object>> save(@PathVariable String id,@RequestBody Map<String,Object> payload){return ApiResponse.success(themes.save(id,payload));}
  @DeleteMapping("/{id}") public ApiResponse<Map<String,Object>> delete(@PathVariable String id,@RequestParam long revision){return ApiResponse.success(themes.delete(id,revision));}
  @PostMapping("/{id}/images") public ApiResponse<Map<String,Object>> image(@PathVariable String id,@RequestParam MultipartFile file,@RequestParam String requestId,@RequestParam long revision){return ApiResponse.success(themes.upload(id,file,requestId,revision,false));}
  @PostMapping("/{id}/imports/zip") public ApiResponse<Map<String,Object>> zip(@PathVariable String id,@RequestParam MultipartFile file,@RequestParam String requestId,@RequestParam long revision){return ApiResponse.success(themes.upload(id,file,requestId,revision,true));}
  @GetMapping("/{id}/preview") public ApiResponse<Map<String,Object>> preview(@PathVariable String id,@RequestParam long revision){return ApiResponse.success(themes.preview(id,revision));}
  @PostMapping("/{id}/activate") public ApiResponse<Map<String,Object>> activate(@PathVariable String id,@RequestBody Map<String,Object> payload){return ApiResponse.success(themes.activate(id,payload));}
  @PostMapping("/{id}/publish") public ApiResponse<Map<String,Object>> publish(@PathVariable String id,@RequestBody Map<String,Object> payload){return ApiResponse.success(themes.publish(id,payload));}
  @PostMapping("/activate-builtin") public ApiResponse<Map<String,Object>> builtin(@RequestBody Map<String,Object> payload){return ApiResponse.success(themes.activate("builtin",payload));}
}
