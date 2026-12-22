package com.growthclub.media;

import com.growthclub.common.ApiResponse;
import com.growthclub.service.MemberService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.util.*;

@RestController
public class MediaController {
  private final MediaUploadCoordinator uploads;
  private final CourseMedia courses;
  private final MemberService member;
  public MediaController(MediaUploadCoordinator uploads,CourseMedia courses,MemberService member){this.uploads=uploads;this.courses=courses;this.member=member;}
  private String owner(){member.requirePermission("manage_courses");return CourseMedia.owner();}
  @PostMapping("/admin/media/uploads") public ApiResponse<?> create(@RequestBody Map<String,Object> body){return ApiResponse.success(uploads.create(owner(),body));}
  @GetMapping("/admin/media/uploads") public ApiResponse<?> list(){return ApiResponse.success(uploads.list(owner()));}
  @GetMapping("/admin/media/uploads/{id}") public ApiResponse<?> get(@PathVariable String id){return ApiResponse.success(uploads.get(owner(),id));}
  @PutMapping(value="/admin/media/uploads/{id}/parts/{index}",consumes=MediaType.APPLICATION_OCTET_STREAM_VALUE)
  public ApiResponse<?> part(@PathVariable String id,@PathVariable int index,@RequestHeader("X-Chunk-SHA256")String hash,HttpServletRequest request)throws IOException{
    return ApiResponse.success(uploads.put(owner(),id,index,request.getContentLengthLong(),hash,request.getInputStream()));
  }
  @PostMapping("/admin/media/uploads/{id}/complete") public ApiResponse<?> complete(@PathVariable String id){return ApiResponse.success(uploads.complete(owner(),id));}
  @PostMapping("/admin/media/uploads/{id}/cancel") public ApiResponse<?> cancel(@PathVariable String id){return ApiResponse.success(uploads.cancel(owner(),id));}
  @GetMapping("/admin/media/assets") public ApiResponse<?> assets(){return ApiResponse.success(courses.listAssets());}
  @PostMapping("/admin/media/assets/{id}/playback") public ApiResponse<?> preview(@PathVariable String id,@RequestBody(required=false)Map<String,Object> body){return ApiResponse.success(courses.preview(id,download(body)));}
  @PostMapping("/member/courses/{id}/playback") public ApiResponse<?> playback(@PathVariable long id,@RequestBody(required=false)Map<String,Object> body){return ApiResponse.success(courses.playback(id,download(body)));}
  private boolean download(Map<String,Object> body){return body!=null&&"download".equals(body.get("purpose"));}
  @RequestMapping(value="/media/stream/{grant}",method={RequestMethod.GET,RequestMethod.HEAD})
  public ResponseEntity<Void> stream(@PathVariable String grant){
    var result=courses.stream(grant);
    var response=ResponseEntity.ok().contentType(MediaType.valueOf("video/mp4"));
    result.forEach((name,value)->response.header(name,value));
    return response.header(HttpHeaders.CACHE_CONTROL,"private, no-store").header("Referrer-Policy","no-referrer").build();
  }
}
