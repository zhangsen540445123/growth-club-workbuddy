package com.growthclub.publiccontent;

import com.growthclub.common.*;
import com.growthclub.media.CourseMedia;
import com.growthclub.service.MemberService;
import com.growthclub.storage.StorageService;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class CourseMaterialsController {
  private final CourseMaterials materials;private final MemberService members;private final CourseMedia media;private final StorageService storage;
  public CourseMaterialsController(CourseMaterials materials,MemberService members,CourseMedia media,StorageService storage){this.materials=materials;this.members=members;this.media=media;this.storage=storage;}
  @GetMapping("/public/library") public ApiResponse<?> library(@RequestParam(required=false)String type,@RequestParam(defaultValue="")String q,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int size){return ApiResponse.success(materials.catalog(type,q,page,size));}
  @PostMapping("/admin/course-attachments") public ApiResponse<?> upload(@RequestParam("file")MultipartFile file){members.requirePermission("manage_courses");return ApiResponse.success(materials.upload(file));}
  @GetMapping("/public/courses/{id}") public ApiResponse<?> detail(@PathVariable long id){return ApiResponse.success(materials.publicCourse(id));}
  @GetMapping("/public/courses/{id}/playback") public ApiResponse<?> playback(@PathVariable long id){return ApiResponse.success(media.publicPlayback(id));}
  @GetMapping("/public/courses/{id}/attachments/{fileId}") public ResponseEntity<Resource> publicFile(@PathVariable long id,@PathVariable long fileId){return file(id,fileId,true);}
  @GetMapping("/member/courses/{id}/attachments/{fileId}") public ResponseEntity<Resource> memberFile(@PathVariable long id,@PathVariable long fileId){members.requireActiveMember();return file(id,fileId,false);}
  private ResponseEntity<Resource> file(long id,long fileId,boolean publicOnly){var row=materials.file(id,fileId,publicOnly);return ResponseEntity.ok().contentType(MediaType.parseMediaType(Maps.text(row.get("contentType")))).header(HttpHeaders.CACHE_CONTROL,"private, no-store").header("X-Content-Type-Options","nosniff").header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(Maps.keep(row.get("originalName"),"attachment")).build().toString()).body(storage.load(row));}
}
