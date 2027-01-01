package com.growthclub.member;

import com.growthclub.common.ApiResponse;
import com.growthclub.service.MemberService;
import com.growthclub.service.MemberExperienceService;
import com.growthclub.service.AdminService;
import com.growthclub.common.ApiException;
import com.growthclub.auth.WeChatClient;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/member")
public class MemberController {
  private final MemberService member;
  private final MemberExperienceService experience;
  private final AdminService admin;
  private final WeChatClient wechat;
  @org.springframework.beans.factory.annotation.Autowired private com.growthclub.qa.QaService qa;
  public MemberController(MemberService member,MemberExperienceService experience,AdminService admin,WeChatClient wechat) { this.member = member;this.experience=experience;this.admin=admin;this.wechat=wechat; }

  @GetMapping("/state") public ApiResponse<Map<String,Object>> state() { return ApiResponse.success(experience.enrichState(member.myState())); }
  @GetMapping("/feed-badge") public ApiResponse<Map<String,Object>> feedBadge() { return ApiResponse.success(experience.feedBadge()); }
  @PostMapping("/feed/read") public ApiResponse<Map<String,Object>> feedRead() { return ApiResponse.success(experience.touchFeed()); }
  public record FeedPreference(boolean hide) {}
  @PostMapping("/feed/preference") public ApiResponse<Map<String,Object>> feedPreference(@RequestBody FeedPreference r) { return ApiResponse.success(experience.setFeedBadge(r.hide())); }
  @GetMapping("/courses/continue") public ApiResponse<Map<String,Object>> continueLearning() { return ApiResponse.success(experience.continueLearning()); }
  @GetMapping("/courses/stats") public ApiResponse<Map<String,Object>> courseStats() { return ApiResponse.success(experience.courseStats()); }
  @GetMapping("/enums") public ApiResponse<Map<String,Object>> enums() { return ApiResponse.success(member.enums()); }
  @GetMapping("/identity") public ApiResponse<Map<String,Object>> identity() { return ApiResponse.success(member.identity()); }

  public record CourseMark(long courseId, boolean completed) {}
  @PostMapping("/courses/mark") public ApiResponse<Map<String,Object>> mark(@RequestBody CourseMark r) { return ApiResponse.success(member.markCourse(r.courseId(), r.completed())); }
  @PostMapping("/courses/{id}/view") public ApiResponse<Map<String,Object>> view(@PathVariable long id) { return ApiResponse.success(member.viewCourse(id)); }
  public record CourseProgress(double position, boolean completed) {}
  @PostMapping("/courses/{id}/progress") public ApiResponse<Map<String,Object>> progress(@PathVariable long id, @RequestBody CourseProgress r) { return ApiResponse.success(member.courseProgress(id, r.position(), r.completed())); }

  public record PostRequest(Long id, String tag, String title, String body, String visibility, Long courseId, String imagePath, String kind) {}
  @PostMapping("/posts") public ApiResponse<Map<String,Object>> upsert(@RequestBody PostRequest r) {
    return ApiResponse.success(member.upsertPost(r.id(), r.tag(), r.title(), r.body(), r.visibility(), r.courseId(), r.imagePath(), r.kind()));
  }
  @DeleteMapping("/posts/{id}") public ApiResponse<Map<String,Object>> deletePost(@PathVariable long id) { return ApiResponse.success(member.deletePost(id)); }
  @GetMapping("/posts") public ApiResponse<Map<String,Object>> posts(@RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="30") int size) { return ApiResponse.success(member.postsPage(page,size)); }
  @GetMapping("/posts/search") public ApiResponse<Map<String,Object>> search(@RequestParam(defaultValue="") String q,@RequestParam(defaultValue="50") int limit) { return ApiResponse.success(member.searchPosts(q,limit)); }
  @GetMapping("/posts/{id}") public ApiResponse<Map<String,Object>> post(@PathVariable long id) { return ApiResponse.success(member.postById(id)); }
  public record PostLinkRequest(String envVersion) {}
  @PostMapping("/posts/{id}/link") public ApiResponse<Map<String,Object>> postLink(@PathVariable long id,@RequestBody PostLinkRequest r) {
    var post=member.postById(id);
    if(Boolean.TRUE.equals(post.get("private")))throw ApiException.forbidden("private_post","私人记录不能生成外链。");
    return ApiResponse.success(Map.of("url",wechat.getPostLink(id,r.envVersion()==null?"release":r.envVersion())));
  }
  @PostMapping("/posts/{id}/moderation") public ApiResponse<Map<String,Object>> moderate(@PathVariable long id,@RequestBody Map<String,Object> patch) {
    member.requireActiveMember();
    if(patch.keySet().stream().anyMatch(k->!List.of("pinned","featured","hidden","tag").contains(k)))throw ApiException.badRequest("invalid_input","不支持的动态操作。");
    return ApiResponse.success(admin.setPost(id,patch));
  }
  public record CommentRequest(long postId, String body, String toName) {}
  @PostMapping("/comments") public ApiResponse<Map<String,Object>> comment(@RequestBody CommentRequest r) { return ApiResponse.success(member.addComment(r.postId(),r.body(),r.toName())); }
  @DeleteMapping("/comments/{id}") public ApiResponse<Map<String,Object>> deleteComment(@PathVariable long id) { return ApiResponse.success(member.deleteComment(id)); }
  @PostMapping("/posts/{id}/like") public ApiResponse<Map<String,Object>> like(@PathVariable long id) { return ApiResponse.success(member.toggleLike(id)); }
  @PostMapping("/posts/{id}/bookmark") public ApiResponse<Map<String,Object>> bookmark(@PathVariable long id) { return ApiResponse.success(member.toggleBookmark(id)); }

  public record ReviewRequest(String week, List<String> answers, String visibility, boolean draft) {}
  @GetMapping("/reviews/template") public ApiResponse<List<String>> reviewTemplate() { return ApiResponse.success(member.reviewTemplate()); }
  @PostMapping("/reviews") public ApiResponse<Map<String,Object>> review(@RequestBody ReviewRequest r) { return ApiResponse.success(member.saveReview(r.week(), r.answers(), r.visibility(), r.draft())); }
  public record QuestionRequest(String body, String visibility) {}
  @PostMapping("/questions") public ApiResponse<Map<String,Object>> question(@RequestBody Map<String,Object> r) { return ApiResponse.success(qa.submit(r)); }
  public record AnswerRequest(String body) {}
  @PostMapping("/questions/{id}/answers") public ApiResponse<Map<String,Object>> answer(@PathVariable long id, @RequestBody AnswerRequest r) { return ApiResponse.success(member.answerQuestion(id, r.body())); }
  public record ArchiveRequest(String kind, Object value, Integer year) {}
  @PostMapping("/archive") public ApiResponse<Map<String,Object>> archive(@RequestBody ArchiveRequest r) { return ApiResponse.success(member.saveArchive(r.kind(), r.value(), r.year())); }
  public record LetterArchiveRequest(String letter, String vision) {}
  @PostMapping("/archive/letter") public ApiResponse<Map<String,Object>> letterArchive(@RequestBody LetterArchiveRequest r) { return ApiResponse.success(member.saveLetterArchive(r.letter(),r.vision())); }
  public record BoxRequest(String badgeKey) {}
  @PostMapping("/boxes/open") public ApiResponse<Map<String,Object>> box(@RequestBody BoxRequest r) { return ApiResponse.success(member.openBox(r.badgeKey())); }
  public record AvatarRequest(String path) {}
  @PostMapping("/profile/avatar") public ApiResponse<Map<String,Object>> avatar(@RequestBody AvatarRequest r) { return ApiResponse.success(member.updateMyAvatar(r.path())); }
  public record ProfileRequest(String displayName,String avatarPath,String tag,Boolean hideFeedBadge) {}
  public record TagRequest(String tag) {}
  @PostMapping("/profile/tag") public ApiResponse<Map<String,Object>> tag(@RequestBody TagRequest r) { return ApiResponse.success(member.updateMyTag(r.tag())); }
  @PostMapping("/profile") public ApiResponse<Map<String,Object>> profile(@RequestBody ProfileRequest r) { return ApiResponse.success(experience.updateProfile(r.displayName(),r.avatarPath(),r.tag(),r.hideFeedBadge())); }
  public record PhoneRequest(String phoneCode) {}
  @PostMapping("/profile/phone") public ApiResponse<Map<String,Object>> phone(@RequestBody PhoneRequest r) { return ApiResponse.success(member.updateMyPhone(r.phoneCode())); }

  @GetMapping("/notifications") public ApiResponse<List<Map<String,Object>>> notifications() {
    member.requireActiveMember(); return ApiResponse.success(member.myState().get("notifications") instanceof List<?> l ? (List<Map<String,Object>>) l : List.of());
  }
  @PostMapping("/notifications/{id}/read") public ApiResponse<Map<String,Object>> read(@PathVariable long id) {
    member.requireActiveMember(); return ApiResponse.success(member.markNotificationRead(id));
  }
  @PostMapping("/notifications/read-all") public ApiResponse<Map<String,Object>> readAll() {
    member.requireActiveMember(); return ApiResponse.success(member.markAllNotificationsRead());
  }
}
