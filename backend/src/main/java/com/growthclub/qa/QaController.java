package com.growthclub.qa;

import com.growthclub.common.*;
import com.growthclub.service.MemberService;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class QaController {

  private final QaService qa;
  private final MemberService member;

  public QaController(QaService qa, MemberService member) {
    this.qa = qa;
    this.member = member;
  }

  @GetMapping("/member/qa/current")
  public ApiResponse<?> current() {
    return ApiResponse.success(qa.current());
  }

  @GetMapping("/member/qa/rounds")
  public ApiResponse<?> rounds(
    @RequestParam(required = false) Integer year,
    @RequestParam(defaultValue = "1") int page
  ) {
    return ApiResponse.success(qa.rounds(year, page));
  }

  @GetMapping("/member/qa/rounds/{id}")
  public ApiResponse<?> round(@PathVariable long id) {
    return ApiResponse.success(qa.detail(id));
  }

  @GetMapping("/member/qa/rounds/{id}/transcript")
  public ApiResponse<?> transcript(
    @PathVariable long id,
    @RequestParam(defaultValue = "0") int offset
  ) {
    return ApiResponse.success(qa.transcript(id, offset));
  }

  @GetMapping("/member/qa/questions")
  public ApiResponse<?> questions(
    @RequestParam(required = false) Long roundId,
    @RequestParam(defaultValue = "false") boolean mine,
    @RequestParam(required = false) Integer year,
    @RequestParam(defaultValue = "") String q,
    @RequestParam(defaultValue = "1") int page
  ) {
    return ApiResponse.success(qa.questions(roundId, mine, year, q, page));
  }

  @GetMapping("/member/qa/questions/{id}")
  public ApiResponse<?> question(@PathVariable long id) {
    return ApiResponse.success(qa.questionDetail(id));
  }

  @PostMapping("/member/qa/questions")
  public ApiResponse<?> submit(@RequestBody Map<String, Object> body) {
    return ApiResponse.success(qa.submit(body));
  }

  @PostMapping("/member/qa/questions/{id}/withdraw")
  public ApiResponse<?> withdraw(
    @PathVariable long id,
    @RequestBody Map<String, Object> body
  ) {
    return ApiResponse.success(
      qa.withdraw(id, Maps.integer(body.get("version"), 0))
    );
  }

  @PostMapping("/member/qa/questions/{id}/feedback")
  public ApiResponse<?> feedback(
    @PathVariable long id,
    @RequestBody Map<String, Object> body
  ) {
    return ApiResponse.success(qa.feedback(id, body));
  }

  @GetMapping("/admin/qa/rounds")
  public ApiResponse<?> adminRounds(
    @RequestParam(required = false) Integer year
  ) {
    return ApiResponse.success(qa.adminRounds(year));
  }

  @GetMapping("/admin/qa/rounds/{id}")
  public ApiResponse<?> adminRound(@PathVariable long id) {
    return ApiResponse.success(qa.adminDetail(id));
  }

  @PostMapping("/admin/qa/rounds")
  public ApiResponse<?> saveRound(@RequestBody Map<String, Object> body) {
    return ApiResponse.success(qa.saveRound(body));
  }

  @GetMapping("/admin/qa/questions")
  public ApiResponse<?> adminQuestions(
    @RequestParam(required = false) Long roundId,
    @RequestParam(defaultValue = "1") int page,
    @RequestParam(defaultValue = "全部") String scope,
    @RequestParam(defaultValue = "") String q
  ) {
    return ApiResponse.success(qa.adminQuestionsPage(roundId, page, scope, q));
  }

  @PostMapping("/admin/qa/questions/{id}")
  public ApiResponse<?> organize(
    @PathVariable long id,
    @RequestBody Map<String, Object> body
  ) {
    return ApiResponse.success(qa.organize(id, body));
  }

  @PostMapping("/admin/qa/materials")
  public ApiResponse<?> saveMaterial(@RequestBody Map<String, Object> body) {
    return ApiResponse.success(
      qa.saveMaterial(Maps.longValue(body.get("roundId")), body)
    );
  }

  @GetMapping("/admin/qa/materials/{id}")
  public ApiResponse<?> material(@PathVariable long id) {
    return ApiResponse.success(qa.adminMaterial(id));
  }

  @PostMapping("/admin/qa/materials/{id}/review")
  public ApiResponse<?> review(
    @PathVariable long id,
    @RequestBody Map<String, Object> body
  ) {
    return ApiResponse.success(
      qa.review(id, Maps.flag(body.get("privacyChecked")))
    );
  }

  @PostMapping("/admin/qa/materials/publish")
  public ApiResponse<?> publish(@RequestBody Map<String, Object> body) {
    Object raw = body.get("ids");
    if (!(raw instanceof List<?> items)) throw ApiException.badRequest(
      "invalid_qa",
      "请选择发布内容。"
    );
    var ids = items.stream().map(Maps::longValue).toList();
    if (ids.contains(null)) throw ApiException.badRequest(
      "invalid_qa",
      "资料编号不正确。"
    );
    return ApiResponse.success(qa.publish(ids));
  }

  @PostMapping("/admin/qa/materials/{id}/unpublish")
  public ApiResponse<?> unpublish(@PathVariable long id) {
    return ApiResponse.success(qa.unpublish(id));
  }

  @GetMapping("/admin/qa/rounds/{id}/export")
  public ApiResponse<?> export(
    @PathVariable long id,
    @RequestParam(defaultValue = "false") boolean archive
  ) {
    return ApiResponse.success(qa.export(id, archive));
  }

  @PostMapping("/admin/qa/transcript/import")
  public ApiResponse<?> importTranscript(
    @RequestParam("file") MultipartFile file
  ) throws Exception {
    member.requirePermission("manage_questions");
    return ApiResponse.success(
      Map.of(
        "text",
        TranscriptText.read(
          file.getOriginalFilename(),
          file.getInputStream(),
          file.getSize()
        )
      )
    );
  }
}
