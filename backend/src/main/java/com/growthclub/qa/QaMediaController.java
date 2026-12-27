package com.growthclub.qa;

import com.growthclub.common.ApiResponse;
import com.growthclub.media.*;
import com.growthclub.service.MemberService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
public class QaMediaController {

  private final MediaUploadCoordinator uploads;
  private final QaMedia media;
  private final MemberService member;

  public QaMediaController(
    MediaUploadCoordinator uploads,
    QaMedia media,
    MemberService member
  ) {
    this.uploads = uploads;
    this.media = media;
    this.member = member;
  }

  private String owner() {
    member.requirePermission("manage_questions");
    return QaMedia.owner();
  }

  @PostMapping("/admin/qa/media/uploads")
  public ApiResponse<?> create(@RequestBody Map<String, Object> body) {
    return ApiResponse.success(uploads.create(owner(), body));
  }

  @GetMapping("/admin/qa/media/uploads")
  public ApiResponse<?> list() {
    return ApiResponse.success(uploads.list(owner()));
  }

  @GetMapping("/admin/qa/media/uploads/{id}")
  public ApiResponse<?> get(@PathVariable String id) {
    return ApiResponse.success(uploads.get(owner(), id));
  }

  @PutMapping(
    value = "/admin/qa/media/uploads/{id}/parts/{index}",
    consumes = "application/octet-stream"
  )
  public ApiResponse<?> part(
    @PathVariable String id,
    @PathVariable int index,
    @RequestHeader("X-Chunk-SHA256") String hash,
    HttpServletRequest req
  ) throws Exception {
    return ApiResponse.success(
      uploads.put(
        owner(),
        id,
        index,
        req.getContentLengthLong(),
        hash,
        req.getInputStream()
      )
    );
  }

  @PostMapping("/admin/qa/media/uploads/{id}/complete")
  public ApiResponse<?> complete(@PathVariable String id) {
    return ApiResponse.success(uploads.complete(owner(), id));
  }

  @PostMapping("/admin/qa/media/uploads/{id}/cancel")
  public ApiResponse<?> cancel(@PathVariable String id) {
    return ApiResponse.success(uploads.cancel(owner(), id));
  }

  @GetMapping("/admin/qa/media/assets")
  public ApiResponse<?> assets() {
    return ApiResponse.success(media.assets());
  }

  @PostMapping("/admin/qa/media/assets/{id}/playback")
  public ApiResponse<?> preview(@PathVariable String id) {
    return ApiResponse.success(media.preview(id));
  }

  @PostMapping("/member/qa/rounds/{id}/playback")
  public ApiResponse<?> playback(@PathVariable long id) {
    return ApiResponse.success(media.playback(id));
  }
}
