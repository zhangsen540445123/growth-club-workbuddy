package com.growthclub.vod;

import com.growthclub.common.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;

@RestController
@RequestMapping("/admin/vod")
public class VodController {
  private final VodService service;
  public VodController(VodService service){this.service=service;}
  @GetMapping("/configuration") public ApiResponse<?> configuration(){return ApiResponse.success(service.configuration());}
  @PostMapping("/initialize") public ApiResponse<?> initialize(){return ApiResponse.success(service.initialize());}
  @GetMapping("/recordings") public ApiResponse<?> recordings(@RequestParam long start,@RequestParam long end,@RequestParam(defaultValue="1")int page){return ApiResponse.success(service.recordings(start,end,page));}
  @GetMapping("/recordings/{id}/files") public ApiResponse<?> files(@PathVariable String id){return ApiResponse.success(service.recordingFiles(id));}
  @PostMapping("/imports") public ApiResponse<?> create(@RequestBody Map<String,Object> body){return ApiResponse.success(service.create(Maps.text(body.get("recordId")),Maps.text(body.get("fileId"))));}
  @PostMapping("/local/uploads") public ApiResponse<?> createLocal(@RequestBody Map<String,Object> body){return ApiResponse.success(service.createLocal(body));}
  @GetMapping("/local/uploads/{id}") public ApiResponse<?> localUpload(@PathVariable String id){return ApiResponse.success(service.localUpload(id));}
  @PutMapping(value="/local/uploads/{id}/parts/{index}",consumes=MediaType.APPLICATION_OCTET_STREAM_VALUE)
  public ApiResponse<?> localPart(@PathVariable String id,@PathVariable int index,@RequestHeader("X-Chunk-SHA256")String hash,HttpServletRequest request)throws IOException{
    return ApiResponse.success(service.localPart(id,index,request.getContentLengthLong(),hash,request.getInputStream()));
  }
  @PostMapping("/local/uploads/{id}/complete") public ApiResponse<?> completeLocal(@PathVariable String id){return ApiResponse.success(service.completeLocal(id));}
  @PostMapping("/local/uploads/{id}/cancel") public ApiResponse<?> cancelLocal(@PathVariable String id){return ApiResponse.success(service.cancelLocal(id));}
  @GetMapping("/imports") public ApiResponse<?> tasks(@RequestParam(defaultValue="1")int page){return ApiResponse.success(service.tasks(page));}
  @GetMapping("/imports/{id}") public ApiResponse<?> task(@PathVariable String id){return ApiResponse.success(service.task(id));}
  @PostMapping("/imports/{id}/{action:pause|resume|retry|cancel}") public ApiResponse<?> action(@PathVariable String id,@PathVariable String action,@RequestBody Map<String,Object> body){return ApiResponse.success(service.action(id,action,Maps.integer(body.get("version"),-1)));}
  @PostMapping("/imports/{id}/retry-transcript") public ApiResponse<?> transcriptRetry(@PathVariable String id){return ApiResponse.success(service.retryTranscript(id));}
  @GetMapping("/assets") public ApiResponse<?> assets(@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="false")boolean ready){return ApiResponse.success(service.assets(page,ready));}
  @PostMapping("/assets/{id}/playback") public ApiResponse<?> preview(@PathVariable String id){return ApiResponse.success(service.playback(id,true,true,false));}
  @DeleteMapping("/assets/{id}") public ApiResponse<?> delete(@PathVariable String id){return ApiResponse.success(service.remove(id));}
  @GetMapping("/assets/{id}/transcript") public ResponseEntity<String> transcript(@PathVariable String id,@RequestParam(defaultValue="false")boolean download){
    return ResponseEntity.ok().contentType(new MediaType("text","plain",java.nio.charset.StandardCharsets.UTF_8))
        .header(HttpHeaders.CACHE_CONTROL,"private, no-store").header("X-Content-Type-Options","nosniff")
        .header(HttpHeaders.CONTENT_DISPOSITION,download?"attachment; filename=transcript.txt":"inline").body(service.transcript(id));
  }
}
