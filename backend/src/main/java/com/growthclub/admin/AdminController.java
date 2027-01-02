package com.growthclub.admin;

import com.growthclub.common.ApiResponse;
import com.growthclub.common.ApiException;
import com.growthclub.common.ErrorMessages;
import com.growthclub.service.AdminService;
import com.growthclub.service.MemberIdentityMigrationService;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin")
public class AdminController {
  private final AdminService admin;
  private final MemberIdentityMigrationService migrations;
  public AdminController(AdminService admin,MemberIdentityMigrationService migrations) { this.admin=admin;this.migrations=migrations; }

  @GetMapping("/state") public ApiResponse<Map<String,Object>> state(){return ApiResponse.success(admin.state());}
  @GetMapping("/stats") public ApiResponse<Map<String,Object>> stats(){return ApiResponse.success(admin.stats());}
  @GetMapping("/posts") public ApiResponse<Map<String,Object>> posts(@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="50") int size,@RequestParam(required=false) String kind,@RequestParam(required=false) String search,@RequestParam(required=false) String scope,@RequestParam(required=false) Integer year){return ApiResponse.success(admin.postsPage(page,size,kind,search,scope,year));}
  @PostMapping("/courses") public ApiResponse<Map<String,Object>> course(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveCourse(p));}
  @PostMapping("/courses/{id}/publish") public ApiResponse<Map<String,Object>> publishCourse(@PathVariable long id,@RequestBody Map<String,Object> p){return ApiResponse.success(admin.publishCourse(id,Boolean.TRUE.equals(p.get("published"))));}
  @PostMapping("/month-themes") public ApiResponse<Map<String,Object>> month(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveMonth(intval(p.get("year")),intval(p.get("month")),str(p.get("title")),bool(p.get("published"))));}
  @PostMapping("/config") public ApiResponse<Map<String,Object>> config(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveConfig(str(p.get("key")),p.get("value")));}
  @PostMapping("/templates") public ApiResponse<Map<String,Object>> template(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveTemplate(p));}
  @PostMapping("/review-questions") public ApiResponse<Map<String,Object>> reviewQuestion(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveReviewQuestion(p));}
  @DeleteMapping("/review-questions/{id}") public ApiResponse<Map<String,Object>> deleteReviewQuestion(@PathVariable long id){return ApiResponse.success(admin.deleteReviewQuestion(id));}
  @PostMapping("/tags") public ApiResponse<Map<String,Object>> tag(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveTag(p));}
  @DeleteMapping("/tags/{key}") public ApiResponse<Map<String,Object>> deleteTag(@PathVariable String key){return ApiResponse.success(admin.deleteTag(key));}
  @PostMapping("/tags/{key}/delete") public ApiResponse<Map<String,Object>> deleteTagPost(@PathVariable String key){return ApiResponse.success(admin.deleteTag(key));}
  @PostMapping("/invites") public ApiResponse<Map<String,Object>> invite(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.createInvite(p));}
  @PostMapping("/invites/{id}") public ApiResponse<Map<String,Object>> updateInvite(@PathVariable long id,@RequestBody Map<String,Object> p){return ApiResponse.success(admin.updateInvite(id,p));}
  @DeleteMapping("/invites/{id}") public ApiResponse<Map<String,Object>> deleteInvite(@PathVariable long id,@RequestParam(defaultValue="false") boolean force){return ApiResponse.success(admin.deleteInvite(id,force));}
  @PostMapping("/members/import") public ApiResponse<Map<String,Object>> importMembers(@RequestBody Map<String,Object> p){@SuppressWarnings("unchecked") List<Map<String,Object>> members=(List<Map<String,Object>>)p.getOrDefault("members",List.of());return ApiResponse.success(admin.importMembers(members,com.growthclub.common.MembershipLabels.year(p.get("year"),com.growthclub.common.MembershipLabels.calendarYear())));}
  @PostMapping("/members") public ApiResponse<Map<String,Object>> saveMember(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveMember(p));}
  @PostMapping("/members/{userId}/deactivate") public ApiResponse<Map<String,Object>> deactivateMember(@PathVariable String userId){return ApiResponse.success(admin.deactivateMember(userId));}
  @PostMapping("/members/role") public ApiResponse<Map<String,Object>> role(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.setRole(str(p.get("userId")),str(p.get("role"))));}
  @PostMapping("/members/migrate-contact") public ApiResponse<Map<String,Object>> migrateContact(@RequestBody Map<String,Object> p){return ApiResponse.success(migrations.migrate(str(p.get("oldPhone")),str(p.get("newPhone"))));}
  @PostMapping("/members/bulk-year") public ApiResponse<Map<String,Object>> bulkYear(@RequestBody Map<String,Object> p){
    if(!(p.get("userIds") instanceof List<?> ids)||ids.stream().anyMatch(id->!(id instanceof String)))throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    return ApiResponse.success(admin.bulkMemberYear(intval(p.get("year")),ids.stream().map(String::valueOf).toList()));
  }
  @PostMapping("/posts/{id}") public ApiResponse<Map<String,Object>> setPost(@PathVariable long id,@RequestBody Map<String,Object> p){Map<String,Object> patch=p.get("patch") instanceof Map<?,?> m?cast(m):p;return ApiResponse.success(admin.setPost(id,patch));}
  @PostMapping("/posts/{id}/feedback") public ApiResponse<Map<String,Object>> feedback(@PathVariable long id,@RequestBody Map<String,Object> p){return ApiResponse.success(admin.commentPost(id,str(p.get("body"))));}
  @PostMapping("/team-posts") public ApiResponse<Map<String,Object>> teamPost(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.teamPost(str(p.get("title")),str(p.get("body")),str(p.get("bodyHtml")),bool(p.get("pinned"))));}
  @PostMapping("/questions/{id}/answers") public ApiResponse<Map<String,Object>> answer(@PathVariable long id,@RequestBody Map<String,Object> p){return ApiResponse.success(admin.answerQuestion(id,str(p.get("body"))));}
  @PostMapping("/questions/{id}/status") public ApiResponse<Map<String,Object>> qstatus(@PathVariable long id,@RequestBody Map<String,Object> p){return ApiResponse.success(admin.setQuestionStatus(id,str(p.get("status"))));}
  @PostMapping("/logs/query") public ApiResponse<Map<String,Object>> logs(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.logs(intval(p.get("page")),intval(p.get("size")),str(p.get("action")),str(p.containsKey("search")?p.get("search"):p.get("q")),str(p.get("actor")),str(p.get("from")),str(p.get("to"))));}
  @PostMapping("/rules") public ApiResponse<Map<String,Object>> rule(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveRule(str(p.get("kind")),intval(p.get("points")),intval(p.get("dailyCap")),bool(p.get("enabled"))));}
  @PostMapping("/badges") public ApiResponse<Map<String,Object>> badge(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveBadge(p));}
  @PostMapping("/permissions") public ApiResponse<Map<String,Object>> permission(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.savePermission(str(p.get("role")),str(p.get("key")),bool(p.get("enabled"))));}
  @PostMapping("/announcements") public ApiResponse<Map<String,Object>> announcement(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveAnnouncement(p));}
  @PostMapping("/announcements/{id}/publish") public ApiResponse<Map<String,Object>> publishAnnouncement(@PathVariable long id,@RequestBody Map<String,Object> p){return ApiResponse.success(admin.publishAnnouncement(id,bool(p.get("published"))));}
  @PostMapping("/feedback") public ApiResponse<Map<String,Object>> saveFeedback(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveFeedback(p));}
  @PostMapping("/feedback/{id}/publish") public ApiResponse<Map<String,Object>> publishFeedback(@PathVariable long id){return ApiResponse.success(admin.publishFeedback(id));}
  @PostMapping("/years") public ApiResponse<Map<String,Object>> year(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.saveYear(intval(p.get("year")),str(p.get("theme")),bool(p.get("active"))));}
  @PostMapping("/years/{year}/activate") public ApiResponse<Map<String,Object>> activateYear(@PathVariable int year){return ApiResponse.success(admin.setActiveYear(year));}
  @GetMapping("/course-stats") public ApiResponse<Map<String,Object>> courseStats(){return ApiResponse.success(admin.courseStats());}
  @PostMapping("/export-csv") public ApiResponse<Map<String,Object>> exportCsv(@RequestBody Map<String,Object> p){return ApiResponse.success(admin.exportCsv(str(p.get("kind")),p.get("year")==null?null:intval(p.get("year"))));}
  @GetMapping("/export") public ApiResponse<Map<String,Object>> exportBackup(){return ApiResponse.success(admin.exportBackup());}
  @PostMapping("/restore/preview") public ApiResponse<Map<String,Object>> preview(@RequestBody Map<String,Object> p){@SuppressWarnings("unchecked") Map<String,Object> backup=p.get("backup") instanceof Map<?,?> m?cast(m):p;return ApiResponse.success(admin.restorePreview(backup));}
  @PostMapping("/restore") public ApiResponse<Map<String,Object>> restore(@RequestBody Map<String,Object> p){@SuppressWarnings("unchecked") Map<String,Object> backup=p.get("backup") instanceof Map<?,?> m?cast(m):p;return ApiResponse.success(admin.restoreBackup(backup));}
  private static int intval(Object v){
    try{return v instanceof Number n?n.intValue():(v==null?0:Integer.parseInt(String.valueOf(v)));}
    catch(NumberFormatException e){throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));}
  }
  private static String str(Object v){return v==null?null:String.valueOf(v);}
  private static boolean bool(Object v){return v instanceof Boolean b?b:"1".equals(String.valueOf(v))||"true".equalsIgnoreCase(String.valueOf(v));}
  @SuppressWarnings("unchecked") private static Map<String,Object> cast(Map<?,?> m){Map<String,Object> o=new java.util.LinkedHashMap<>();for(var e:m.entrySet())o.put(String.valueOf(e.getKey()),e.getValue());return o;}
}
