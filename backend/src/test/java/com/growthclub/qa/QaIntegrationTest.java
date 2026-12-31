package com.growthclub.qa;

import static org.junit.jupiter.api.Assertions.*;

import com.growthclub.common.*;
import com.growthclub.security.AuthPrincipal;
import com.growthclub.service.MemberService;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
  properties = { "app.admin.password=", "app.qa.notification-delay=3600000", "app.vod.environment=test" }
)
@EnabledIfEnvironmentVariable(named = "GCW_QA_DB_URL", matches = ".+")
class QaIntegrationTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry r) {
    String url = System.getenv("GCW_QA_DB_URL");
    if (
      !url.startsWith("jdbc:mysql://127.0.0.1:") ||
      !url.contains("/gcw_parity_qa")
    ) throw new IllegalArgumentException("Isolated QA DB required");
    r.add("spring.datasource.url", () -> url);
    r.add("spring.datasource.username", () -> "gcw_test");
    r.add("spring.datasource.password", () -> "gcw_test_only");
  }

  @Autowired
  QaService qa;

  @Autowired
  JdbcTemplate db;

  @Autowired
  MemberService member;

  @Autowired
  PlatformTransactionManager tx;

  String prefix;
  String alice, bob;

  @BeforeEach
  void prepare() {
    prefix = "qa-" + UUID.randomUUID().toString().substring(0, 12);
    alice = prefix + "-a";
    bob = prefix + "-b";
    for (String uid : List.of(alice, bob))
      db.update(
        "INSERT INTO gcw_profiles(user_id,member_no,display_name,role,status) VALUES(?,?,?,'member','active')",
        uid,
        uid,
        uid
      );
    login("qa-admin", "admin");
  }

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  void login(String uid, String role) {
    SecurityContextHolder.getContext().setAuthentication(
      new UsernamePasswordAuthenticationToken(
        new AuthPrincipal(
          uid,
          "admin".equals(role) ? "admin" : "member",
          role,
          uid
        ),
        null,
        List.of()
      )
    );
  }

  Map<String, Object> settings() {
    var n = LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
    return Maps.map(
      "year",
      2090,
      "issue",
      db.queryForObject(
        "SELECT COALESCE(MAX(issue),0)+1 FROM gcw_qa_rounds WHERE year=2090",
        Integer.class
      ),
      "title",
      prefix,
      "opensAt",
      n.minusHours(1).toString(),
      "closesAt",
      n.plusHours(1).toString(),
      "capacity",
      1,
      "enabled",
      true,
      "isCurrent",
      true
    );
  }

  long create() {
    return Maps.longValue(qa.saveRound(settings()).get("id"));
  }

  Map<String, Object> input(long r, String visibility, int version) {
    return Maps.map(
      "roundId",
      r,
      "situation",
      "背景",
      "problem",
      "问题",
      "actionText",
      "尝试",
      "helpText",
      "期待",
      "visibility",
      visibility,
      "version",
      version
    );
  }

  @SuppressWarnings("unchecked")
  Map<String, Object> map(Object o) {
    return (Map<String, Object>) o;
  }

  long submit(long r, String user, String visibility) {
    login(user, "member");
    return Maps.longValue(qa.submit(input(r, visibility, 0)).get("id"));
  }

  @Test
  void roundPhasesAndPersonalStatusUseServerTime() {
    long r = create();
    String current = "CONVERT_TZ(UTC_TIMESTAMP(3),'+00:00','+08:00')";
    db.update("UPDATE gcw_qa_rounds SET opens_at=" + current + "+INTERVAL 1 HOUR,closes_at=" + current + "+INTERVAL 2 HOUR WHERE id=?", r);
    login(alice, "member");
    assertEquals("scheduled", qa.detail(r).get("phase"));
    assertEquals(false, qa.detail(r).get("canSubmit"));
    db.update("UPDATE gcw_qa_rounds SET opens_at=" + current + "-INTERVAL 1 HOUR WHERE id=?", r);
    assertEquals("open", qa.detail(r).get("phase"));
    qa.submit(input(r, "private", 0));
    assertEquals("full", qa.detail(r).get("phase"));
    assertEquals(true, qa.detail(r).get("canEdit"));
    db.update("UPDATE gcw_qa_rounds SET closes_at=" + current + "-INTERVAL 1 MINUTE, live_starts_at=" + current + "+INTERVAL 1 HOUR,live_ends_at=" + current + "+INTERVAL 2 HOUR WHERE id=?", r);
    assertEquals("upcoming", qa.detail(r).get("phase"));
    assertEquals(true, qa.detail(r).get("submitted"));
    assertEquals(false, qa.detail(r).get("canEdit"));
    db.update("UPDATE gcw_qa_rounds SET live_starts_at=" + current + "-INTERVAL 30 SECOND WHERE id=?", r);
    assertEquals("live", qa.detail(r).get("phase"));
    db.update("UPDATE gcw_qa_rounds SET live_ends_at=" + current + "-INTERVAL 1 SECOND WHERE id=?", r);
    assertEquals("preparing", qa.detail(r).get("phase"));
    db.update("UPDATE gcw_qa_rounds SET archived=1 WHERE id=?", r);
    assertEquals("archived", qa.detail(r).get("phase"));
    db.update("UPDATE gcw_qa_rounds SET cancelled=1 WHERE id=?", r);
    assertEquals("cancelled", qa.detail(r).get("phase"));
  }

  @Test
  void capacityWithdrawalVersionAndRewards() {
    long r = create(),
      q = submit(r, alice, "private");
    long points = db.queryForObject(
      "SELECT COUNT(*) FROM gcw_points_ledger WHERE user_id=? AND kind='question'",
      Long.class,
      alice
    );
    assertThrows(ApiException.class, () -> qa.submit(input(r, "private", 0)));
    login(bob, "member");
    assertThrows(ApiException.class, () -> qa.submit(input(r, "public", 0)));
    login(alice, "member");
    qa.withdraw(q, 1);
    qa.withdraw(q, 1);
    qa.submit(input(r, "public", 2));
    assertEquals(
      points,
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_points_ledger WHERE user_id=? AND kind='question'",
        Long.class,
        alice
      )
    );
    assertEquals(
      1L,
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_questions WHERE round_id=?",
        Long.class,
        r
      )
    );
    assertThrows(ApiException.class, () -> qa.submit(input(r, "private", 1)));
  }

  @Test
  void privacyPublicationVersionsFeedAndFeedback() {
    long r = create(),
      q = submit(r, alice, "private");
    login(bob, "member");
    assertThrows(ApiException.class, () -> qa.questionDetail(q));
    assertTrue(
      ((List<?>) qa.questions(r, false, null, "", 1).get("items")).isEmpty()
    );
    login("qa-admin", "admin");
    long m = Maps.longValue(
      qa
        .saveMaterial(
          r,
          Maps.map("kind", "answer", "questionId", q, "text", "给你的回答")
        )
        .get("id")
    );
    assertThrows(ApiException.class, () -> qa.publish(List.of(m)));
    qa.review(m, true);
    qa.publish(List.of(m));
    qa.publish(List.of(m));
    assertEquals(
      0,
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_qa_feed WHERE question_id=?",
        Integer.class,
        q
      )
    );
    login(alice, "member");
    assertTrue((Boolean) qa.questionDetail(q).get("answerReady"));
    qa.feedback(q, Maps.map("inspired", true, "tryIt", true));
    qa.feedback(q, Maps.map("inspired", true, "tryIt", true));
    assertEquals(
      1,
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_qa_feedback WHERE question_id=?",
        Integer.class,
        q
      )
    );
    login(bob, "member");
    assertThrows(ApiException.class, () -> qa.feedback(q, Map.of()));
    login("qa-admin", "admin");
    long m2 = Maps.longValue(
      qa
        .saveMaterial(
          r,
          Maps.map("kind", "answer", "questionId", q, "text", "新草稿")
        )
        .get("id")
    );
    login(alice, "member");
    assertEquals(
      "给你的回答",
      map(((List<?>) qa.questionDetail(q).get("answers")).getFirst()).get(
          "payload"
        ) instanceof
        Map<?, ?> p
        ? p.get("text")
        : null
    );
    login("qa-admin", "admin");
    qa.review(m2, true);
    qa.publish(List.of(m2));
    qa.unpublish(m2);
    login(alice, "member");
    assertFalse((Boolean) qa.questionDetail(q).get("answerReady"));
  }

  @Test
  void publicFeedUpdatesAndWithdrawnAccess() {
    long r = create(),
      q = submit(r, alice, "public");
    login("qa-admin", "admin");
    long m = Maps.longValue(
      qa
        .saveMaterial(
          r,
          Maps.map("kind", "answer", "questionId", q, "text", "公开回答")
        )
        .get("id")
    );
    qa.review(m, true);
    qa.publish(List.of(m));
    long post = db.queryForObject(
      "SELECT post_id FROM gcw_qa_feed WHERE question_id=?",
      Long.class,
      q
    );
    login(bob, "member");
    assertEquals(q, Maps.longValue(member.postById(post).get("qaQuestionId")));
    login("qa-admin", "admin");
    qa.unpublish(m);
    login(alice, "member");
    assertThrows(ApiException.class, () -> member.postById(post));
  }

  @Test
  void cutoffAndNotificationsAreAuthoritative() {
    long r = create();
    login(alice, "member");
    qa.dispatch();
    qa.dispatch();
    assertEquals(
      1,
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_notifications WHERE user_id=? AND target_type='qa_round' AND target_id=?",
        Integer.class,
        alice,
        String.valueOf(r)
      )
    );
    db.update(
      "UPDATE gcw_qa_rounds SET closes_at=NOW(3)-INTERVAL 1 SECOND WHERE id=?",
      r
    );
    assertThrows(ApiException.class, () -> qa.submit(input(r, "public", 0)));
    login("qa-admin", "admin");
    assertNotNull(qa.export(r, false).get("content"));
  }

  @Test
  void cancelledRoundAndBatchFailureStayUnpublished() {
    long r = create();
    long q = submit(r, alice, "public");
    login("qa-admin", "admin");
    long one = Maps.longValue(
        qa
          .saveMaterial(
            r,
            Maps.map("kind", "answer", "questionId", q, "text", "回答")
          )
          .get("id")
      ),
      two = Maps.longValue(
        qa
          .saveMaterial(r, Maps.map("kind", "transcript", "text", "公开逐字稿"))
          .get("id")
      );
    qa.review(one, true);
    assertThrows(ApiException.class, () -> qa.review(two, false));
    assertThrows(ApiException.class, () -> qa.publish(List.of(one, two)));
    assertEquals(
      "reviewed",
      db.queryForObject(
        "SELECT state FROM gcw_qa_materials WHERE id=?",
        String.class,
        one
      )
    );
    db.update("UPDATE gcw_qa_rounds SET cancelled=1 WHERE id=?", r);
    assertThrows(ApiException.class, () -> qa.publish(List.of(one)));
  }

  @Test
  void concurrentLastSlot() {
    long r = create();
    var pool = Executors.newFixedThreadPool(2);
    var gate = new CountDownLatch(1);
    try {
      var tasks = new ArrayList<Future<Boolean>>();
      for (String uid : List.of(alice, bob))
        tasks.add(
          pool.submit(() -> {
            login(uid, "member");
            gate.await();
            try {
              qa.submit(input(r, "public", 0));
              return true;
            } catch (ApiException e) {
              return false;
            } finally {
              SecurityContextHolder.clearContext();
            }
          })
        );
      gate.countDown();
      int wins = 0;
      for (var t : tasks) if (t.get(20, TimeUnit.SECONDS)) wins++;
      assertEquals(1, wins);
      assertEquals(
        1,
        db.queryForObject(
          "SELECT COUNT(*) FROM gcw_questions WHERE round_id=? AND withdrawn=0",
          Integer.class,
          r
        )
      );
    } catch (Exception e) {
      throw new RuntimeException(e);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void questionRevisionInvalidatesReviewedAndPublishedAnswer() {
    long r = create(),
      q = submit(r, alice, "public");
    login("qa-admin", "admin");
    long m = Maps.longValue(
      qa
        .saveMaterial(
          r,
          Maps.map("kind", "answer", "questionId", q, "text", "原回答")
        )
        .get("id")
    );
    qa.review(m, true);
    qa.publish(List.of(m));
    long post = db.queryForObject(
      "SELECT post_id FROM gcw_qa_feed WHERE question_id=?",
      Long.class,
      q
    );
    login(alice, "member");
    assertThrows(ApiException.class, () ->
      member.upsertPost(
        post,
        "随手记",
        "绕过",
        "内容",
        "public",
        null,
        null,
        "post"
      )
    );
    qa.submit(input(r, "private", 1));
    assertFalse((Boolean) qa.questionDetail(q).get("answerReady"));
    login(bob, "member");
    assertThrows(ApiException.class, () -> member.postById(post));
    assertThrows(ApiException.class, () -> qa.questionDetail(q));
    login("qa-admin", "admin");
    assertThrows(ApiException.class, () -> qa.publish(List.of(m)));
  }

  @Test
  void transcriptIsPagedAndInternalDraftNeverLeaks() {
    long r = create();
    long internal = Maps.longValue(
      qa
        .saveMaterial(
          r,
          Maps.map("kind", "internal", "text", "INTERNAL SECRET")
        )
        .get("id")
    );
    long transcript = Maps.longValue(
      qa
        .saveMaterial(
          r,
          Maps.map("kind", "transcript", "text", "x".repeat(21000))
        )
        .get("id")
    );
    qa.review(transcript, true);
    qa.publish(List.of(transcript));
    assertThrows(ApiException.class, () -> qa.publish(List.of(internal)));
    login(alice, "member");
    String summary = qa.detail(r).toString();
    assertFalse(summary.contains("INTERNAL SECRET"));
    assertFalse(summary.contains("xxxxxxxx"));
    var part = qa.transcript(r, 0);
    assertEquals(8000, Maps.text(part.get("text")).length());
    assertTrue((Boolean) part.get("hasMore"));
    assertEquals(5000, Maps.text(qa.transcript(r, 16000).get("text")).length());
    login("qa-admin", "admin");
    qa.unpublish(transcript);
    login(alice, "member");
    assertThrows(ApiException.class, () -> qa.transcript(r, 0));
  }

  @Autowired
  com.growthclub.service.AdminService admin;

  @Autowired
  com.growthclub.service.MemberExperienceService experience;

  @Test
  void hiddenRoundDoesNotLeaveAnUnreadFeedBadge() {
    long r = create(),
      q = submit(r, alice, "public");
    login("qa-admin", "admin");
    long m = Maps.longValue(
      qa
        .saveMaterial(
          r,
          Maps.map("kind", "answer", "questionId", q, "text", "公开回答")
        )
        .get("id")
    );
    qa.review(m, true);
    qa.publish(List.of(m));
    login(bob, "member");
    long before = ((Number) experience.feedBadge().get("count")).longValue();
    assertTrue(before > 0);
    db.update("UPDATE gcw_qa_rounds SET cancelled=1 WHERE id=?", r);
    assertEquals(
      before - 1,
      ((Number) experience.feedBadge().get("count")).longValue()
    );
  }

  @Test
  void exportIncludesScheduleAndSpeakingOrder() {
    long r = create(),
      q = submit(r, alice, "private");
    login("qa-admin", "admin");
    qa.organize(q, Maps.map("status", "暂缓", "sortOrder", 7));
    db.update("UPDATE gcw_qa_rounds SET closed=1 WHERE id=?", r);
    String content = Maps.text(qa.export(r, false).get("content"));
    assertTrue(content.contains("北京时间"));
    assertTrue(content.contains("讲解顺序：7"));
    assertTrue(content.contains("隐私问题（不得直接公开）"));
    assertTrue(content.contains("S · 背景"));
  }

  @Test
  void rejectsWrongMaterialAssociationAndDuplicateRound() {
    var settings = settings();
    long r = Maps.longValue(qa.saveRound(settings).get("id"));
    assertThrows(ApiException.class, () -> qa.saveRound(settings));
    long q = submit(r, alice, "public");
    login("qa-admin", "admin");
    assertThrows(ApiException.class, () ->
      qa.saveMaterial(
        r,
        Maps.map("kind", "transcript", "questionId", q, "text", "invalid")
      )
    );
  }

  @Test
  void questionChangeClearsFeedbackForOldAnswer() {
    long r = create(),
      q = submit(r, alice, "public");
    login("qa-admin", "admin");
    long m = Maps.longValue(
      qa
        .saveMaterial(
          r,
          Maps.map("kind", "answer", "questionId", q, "text", "旧回答")
        )
        .get("id")
    );
    qa.review(m, true);
    qa.publish(List.of(m));
    login(alice, "member");
    qa.feedback(q, Maps.map("inspired", true));
    qa.submit(input(r, "private", 1));
    assertEquals(
      0,
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_qa_feedback WHERE question_id=?",
        Integer.class,
        q
      )
    );
  }

  @Test
  void malformedBackupRollsBackAllData() {
    long r = create(),
      q = submit(r, alice, "private");
    login("qa-admin", "admin");
    var backup = admin.exportBackup();
    var tables = map(backup.get("tables"));
    var bad = new LinkedHashMap<String, Object>();
    bad.put("id", 999999999L);
    bad.put("round_id", r + 99999999L);
    bad.put("kind", "transcript");
    bad.put("payload", "{\"text\":\"invalid\"}");
    bad.put("created_by", "fixture");
    var materials = new ArrayList<Object>(
      (List<?>) tables.get("gcw_qa_materials")
    );
    materials.add(bad);
    tables.put("gcw_qa_materials", materials);
    assertEquals(
      "invalid_qa_backup",
      assertThrows(ApiException.class, () ->
        admin.restoreBackup(backup)
      ).getErrorCode()
    );
    assertEquals(
      1,
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_questions WHERE id=?",
        Integer.class,
        q
      )
    );
  }

  @Test
  void oldBackupRestoresIntoAnEmptyQaDatabase() {
    new TransactionTemplate(tx).executeWithoutResult(status -> {
      db.update("DELETE FROM gcw_media_grants");
      db.update("DELETE FROM gcw_qa_events");
      db.update("DELETE FROM gcw_qa_feed");
      db.update("DELETE FROM gcw_qa_feedback");
      db.update("DELETE FROM gcw_qa_materials");
      db.update("UPDATE gcw_qa_control SET current_round_id=NULL");
      db.update(
        "DELETE FROM gcw_answers WHERE question_id IN(SELECT id FROM gcw_questions WHERE round_id IS NOT NULL)"
      );
      db.update("DELETE FROM gcw_questions WHERE round_id IS NOT NULL");
      db.update("DELETE FROM gcw_qa_rounds");
      db.update("DELETE FROM gcw_public_content_images");
      db.update("DELETE FROM gcw_public_images");
      db.update("DELETE FROM gcw_public_contents");
      db.update(
        "INSERT INTO gcw_questions(user_id,body,visibility) VALUES(?,'legacy question','private')",
        alice
      );
      var backup = admin.exportBackup();
      var tables = new LinkedHashMap<>(map(backup.get("tables")));
      tables.keySet().removeIf(k -> k.startsWith("gcw_qa_"));
      tables.keySet().removeIf(k -> k.startsWith("gcw_public_"));
      tables.keySet().removeIf(k -> k.startsWith("gcw_vod_") || k.equals("gcw_video_imports") || k.equals("gcw_media_deletions"));
      admin.restoreBackup(Maps.map("schemaVersion", "2.6", "tables", tables));
      assertEquals(
        1,
        db.queryForObject(
          "SELECT COUNT(*) FROM gcw_questions WHERE user_id=? AND body='legacy question'",
          Integer.class,
          alice
        )
      );
      assertEquals(
        1,
        db.queryForObject(
          "SELECT COUNT(*) FROM gcw_qa_control WHERE id=1",
          Integer.class
        )
      );
      status.setRollbackOnly();
    });
  }

  @Test
  void backupRoundtripPreservesQaAndRejectsDestructiveOldBackup() {
    long r = create(),
      q = submit(r, alice, "private");
    login("qa-admin", "admin");
    long m = Maps.longValue(
      qa
        .saveMaterial(
          r,
          Maps.map("kind", "answer", "questionId", q, "text", "备份回答")
        )
        .get("id")
    );
    qa.review(m, true);
    qa.publish(List.of(m));
    var backup = admin.exportBackup();
    assertEquals("2.10", backup.get("schemaVersion"));
    admin.restoreBackup(backup);
    assertEquals(
      "published",
      db.queryForObject(
        "SELECT state FROM gcw_qa_materials WHERE id=?",
        String.class,
        m
      )
    );
    var tables = new LinkedHashMap<>(map(backup.get("tables")));
    tables.keySet().removeIf(k -> k.startsWith("gcw_qa_"));
    tables.keySet().removeIf(k -> k.startsWith("gcw_public_"));
    assertThrows(ApiException.class, () ->
      admin.restoreBackup(Maps.map("schemaVersion", "2.6", "tables", tables))
    );
    assertEquals(
      1,
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_qa_rounds WHERE id=?",
        Integer.class,
        r
      )
    );
  }

  @Test
  void backupRoundtripPreservesCourseDeletionAndPausesPendingCleanup() {
    login("qa-admin", "admin");
    new TransactionTemplate(tx).executeWithoutResult(status -> {
      String asset = UUID.randomUUID().toString(), cleanup = UUID.randomUUID().toString();
      db.update("INSERT INTO gcw_files(owner_user_id,kind,original_name,content_type,size_bytes,storage_path,access_key,visibility,deleted_at) VALUES('admin:qa-admin','video','restore-fixture.mp4','video/mp4',10,'blobs/restore-fixture.mp4',?,'course',NOW(3))", UUID.randomUUID().toString());
      long file = db.queryForObject("SELECT MAX(id) FROM gcw_files", Long.class);
      db.update("INSERT INTO gcw_media_assets(id,owner_id,file_id,status,original_name,duration_seconds,width,height,video_codec) VALUES(?,'admin:qa-admin',?,'DELETING','restore-fixture.mp4',1,320,240,'h264')", asset, file);
      db.update("INSERT INTO gcw_courses(year,month,title,source_type,media_asset_id,published,deleted_at,deleted_by) VALUES(2026,12,'Deleted restore fixture','UPLOAD',?,0,NOW(3),'admin:qa-admin')", asset);
      long course = db.queryForObject("SELECT MAX(id) FROM gcw_courses", Long.class);
      db.update("INSERT INTO gcw_media_deletions(id,resource_type,resource_id,environment,requested_by) VALUES(?,'UPLOAD',?,'test','admin:qa-admin')", cleanup, asset);
      var backup = admin.exportBackup();
      admin.restoreBackup(backup);
      assertNotNull(db.queryForObject("SELECT deleted_at FROM gcw_courses WHERE id=?", Object.class, course));
      assertNotNull(db.queryForObject("SELECT deleted_at FROM gcw_files WHERE id=?", Object.class, file));
      assertEquals("DELETING", db.queryForObject("SELECT status FROM gcw_media_assets WHERE id=?", String.class, asset));
      assertEquals("PAUSED", db.queryForObject("SELECT state FROM gcw_media_deletions WHERE id=?", String.class, cleanup));
      assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM gcw_courses WHERE id=? AND deleted_at IS NULL", Integer.class, course));
      status.setRollbackOnly();
    });
  }
}
