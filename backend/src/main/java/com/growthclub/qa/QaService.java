package com.growthclub.qa;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.*;
import com.growthclub.security.SecurityUtils;
import com.growthclub.service.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Period-based Q&A. All publication decisions use server state, never client flags. */
@Service
public class QaService {

  private final JdbcTemplate db;
  private final MemberService member;
  private final GrowthService growth;
  private final AuditService audit;
  private final ObjectMapper json;
  private final com.growthclub.media.StorageLocations locations;
  private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

  public QaService(
    JdbcTemplate db,
    MemberService member,
    GrowthService growth,
    AuditService audit,
    ObjectMapper json,
    com.growthclub.media.StorageLocations locations
  ) {
    this.db = db;
    this.member = member;
    this.growth = growth;
    this.audit = audit;
    this.json = json;
    this.locations = locations;
  }

  private String uid() {
    return member.currentUserId();
  }

  private void lockChanges() {
    if(db.queryForObject("SELECT paused FROM gcw_media_control WHERE id=1 FOR UPDATE",Integer.class)!=0)throw new ApiException(503,"media_maintenance","数据恢复期间暂停修改。");
    db.queryForList("SELECT id FROM gcw_qa_control WHERE id=1 FOR UPDATE");
  }

  private void manage() {
    member.requirePermission("manage_questions");
  }

  private static final String BEIJING =
    "CONVERT_TZ(UTC_TIMESTAMP(3),'+00:00','+08:00')";

  private LocalDateTime now() {
    return LocalDateTime.parse(
      db.queryForObject(
        "SELECT DATE_FORMAT(" + BEIJING + ",'%Y-%m-%dT%H:%i:%s.%f')",
        String.class
      )
    );
  }

  private static ApiException invalid(String message) {
    return ApiException.badRequest("invalid_qa", message);
  }

  private static ApiException conflict() {
    return new ApiException(409, "qa_changed", "内容已更新，请刷新后再操作。");
  }

  private Map<String, Object> one(String sql, Object... args) {
    var rows = db.queryForList(sql, args);
    if (rows.isEmpty()) throw ApiException.notFound(
      "qa_not_found",
      "答疑内容不存在或不可访问。"
    );
    return rows.getFirst();
  }

  private long insert(String sql, Object... args) {
    var key = new GeneratedKeyHolder();
    db.update(c -> {
      var p = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
      for (int i = 0; i < args.length; i++) p.setObject(i + 1, args[i]);
      return p;
    }, key);
    return Objects.requireNonNull(key.getKey()).longValue();
  }

  private Map<String, Object> round(long id, boolean lock) {
    return one(
      "SELECT * FROM gcw_qa_rounds WHERE id=?" + (lock ? " FOR UPDATE" : ""),
      id
    );
  }

  private Map<String, Object> question(long id, boolean lock) {
    return one(
      "SELECT q.*,p.display_name,p.avatar FROM gcw_questions q LEFT JOIN gcw_profiles p ON p.user_id=q.user_id WHERE q.id=?" +
        (lock ? " FOR UPDATE" : ""),
      id
    );
  }

  private Map<String, Object> material(long id, boolean lock) {
    return one(
      "SELECT * FROM gcw_qa_materials WHERE id=?" + (lock ? " FOR UPDATE" : ""),
      id
    );
  }

  private static LocalDateTime time(Object v) {
    return v == null
      ? null
      : v instanceof Timestamp t
        ? t.toLocalDateTime()
        : LocalDateTime.parse(String.valueOf(v).replace(' ', 'T'));
  }

  private String text(Object value, int max, boolean required) {
    String s = Maps.text(value).trim();
    if ((required && s.isEmpty()) || s.length() > max) throw invalid(
      "内容不能为空或超过长度限制（" + max + "字）。"
    );
    return s;
  }

  private LocalDateTime inputTime(Object v, boolean required) {
    try {
      var t = v == null || Maps.text(v).isBlank() ? null : time(v);
      if (required && t == null) throw new IllegalArgumentException();
      return t;
    } catch (Exception e) {
      throw invalid("请填写有效的北京时间。");
    }
  }

  private Map<String, Object> payload(Map<String, Object> m) {
    try {
      return json.readValue(
        Maps.text(m.get("payload")),
        new TypeReference<>() {}
      );
    } catch (Exception e) {
      throw new IllegalStateException("Invalid stored Q&A material");
    }
  }

  private String write(Object v) {
    try {
      return json.writeValueAsString(v);
    } catch (Exception e) {
      throw new IllegalArgumentException(e);
    }
  }

  private long count(long id) {
    return db.queryForObject(
      "SELECT COUNT(*) FROM gcw_questions WHERE round_id=? AND withdrawn=0",
      Long.class,
      id
    );
  }

  private boolean collecting(Map<String, Object> r, LocalDateTime n) {
    return (
      Maps.flag(r.get("enabled")) &&
      !Maps.flag(r.get("cancelled")) &&
      !Maps.flag(r.get("closed")) &&
      !Maps.flag(r.get("archived")) &&
      !n.isBefore(time(r.get("opens_at"))) &&
      n.isBefore(time(r.get("closes_at")))
    );
  }

  private String phase(Map<String, Object> r, long used, LocalDateTime n) {
    if (Maps.flag(r.get("cancelled"))) return "cancelled";
    if (Maps.flag(r.get("archived"))) return "archived";
    if (n.isBefore(time(r.get("opens_at")))) return "scheduled";
    if (collecting(r, n)) return used >= Maps.integer(r.get("capacity"), 10)
      ? "full"
      : "open";
    var start = time(r.get("live_starts_at"));
    var end = time(r.get("live_ends_at"));
    if (start != null && n.isBefore(start)) return "upcoming";
    if (start != null && end != null && n.isBefore(end)) return "live";
    if (
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_qa_materials WHERE round_id=? AND kind IN ('replay','transcript','answer') AND state='published'",
        Long.class,
        r.get("id")
      ) > 0
    ) return "published";
    return end != null && !n.isBefore(end) ? "preparing" : "closed";
  }

  private Map<String, Object> roundView(Map<String, Object> r, boolean admin) {
    long id = Maps.longValue(r.get("id")),
      used = count(id);
    var n = now();
    var out = Maps.camelMap(r);
    out.remove("createdBy");
    out.put("used", used);
    out.put("phase", phase(r, used, n));
    out.put("serverTime", n.toString() + "+08:00");
    var mine = db.queryForList(
      "SELECT id,withdrawn,version FROM gcw_questions WHERE round_id=? AND user_id=?",
      id,
      uid()
    );
    boolean submitted =
      !mine.isEmpty() && !Maps.flag(mine.getFirst().get("withdrawn"));
    out.put(
      "canSubmit",
      collecting(r, n) &&
        !submitted &&
        used < Maps.integer(r.get("capacity"), 10)
    );
    out.put("canEdit", collecting(r, n) && submitted);
    out.put("canWithdraw", collecting(r, n) && submitted);
    out.put(
      "submitReason",
      submitted
        ? "本期已提交问题。"
        : collecting(r, n)
          ? used >= Maps.integer(r.get("capacity"), 10)
            ? "本期名额已满。"
            : ""
          : n.isBefore(time(r.get("opens_at")))
            ? "尚未到开放时间。"
            : "当前不在开放提问时间内。"
    );
    out.put("myQuestionId", mine.isEmpty() ? null : mine.getFirst().get("id"));
    out.put("submitted", submitted);
    out.put("myVersion", mine.isEmpty() ? 0 : mine.getFirst().get("version"));
    out.put(
      "myAnswerReady",
      submitted &&
        db.queryForObject(
          "SELECT COUNT(*) FROM gcw_qa_materials WHERE question_id=? AND kind='answer' AND state='published'",
          Long.class,
          mine.getFirst().get("id")
        ) > 0
    );
    out.put(
      "materials",
      admin ? adminMaterialSummaries(id) : materialSummaries(id)
    );
    return out;
  }

  public Map<String, Object> current() {
    member.requireActiveMember();
    var rows = db.queryForList(
      "SELECT r.* FROM gcw_qa_control c JOIN gcw_qa_rounds r ON r.id=c.current_round_id WHERE c.id=1 AND r.enabled=1"
    );
    return rows.isEmpty()
      ? Maps.map("round", null)
      : Maps.map("round", roundView(rows.getFirst(), false));
  }

  public Map<String, Object> detail(long id) {
    member.requireActiveMember();
    var r = round(id, false);
    if (!Maps.flag(r.get("enabled"))) throw ApiException.notFound(
      "qa_not_found",
      "答疑尚未开放查看。"
    );
    var view = roundView(r, false);
    return view;
  }

  public Map<String, Object> transcript(long id, int offset) {
    detail(id);
    var rows = db.queryForList(
      "SELECT payload FROM gcw_qa_materials WHERE round_id=? AND kind='transcript' AND state='published' AND EXISTS(SELECT 1 FROM gcw_qa_rounds WHERE id=? AND cancelled=0) ORDER BY id DESC LIMIT 1",
      id,
      id
    );
    if (rows.isEmpty()) throw ApiException.notFound(
      "transcript_unpublished",
      "公开逐字稿尚未发布。"
    );
    String text = Maps.text(payload(rows.getFirst()).get("text"));
    int start = Math.max(0, Math.min(offset, text.length())),
      end = Math.min(text.length(), start + 8000);
    if (
      end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))
    ) end--;
    return Maps.map(
      "text",
      text.substring(start, end),
      "nextOffset",
      end,
      "hasMore",
      end < text.length()
    );
  }

  public Map<String, Object> rounds(Integer year, int page) {
    member.requireActiveMember();
    int p = Math.max(1, page),
      y = year == null ? LocalDate.now(ZONE).getYear() : year;
    var rows = db.queryForList(
      "SELECT * FROM gcw_qa_rounds WHERE enabled=1 AND year=? AND (closed=1 OR cancelled=1 OR archived=1 OR closes_at<=CONVERT_TZ(UTC_TIMESTAMP(3),'+00:00','+08:00')) ORDER BY issue DESC LIMIT 21 OFFSET ?",
      y,
      (p - 1) * 20
    );
    boolean more = rows.size() > 20;
    return Maps.map(
      "items",
      rows
        .stream()
        .limit(20)
        .map(r -> roundView(r, false))
        .toList(),
      "hasMore",
      more,
      "page",
      p,
      "years",
      db.queryForList(
        "SELECT DISTINCT year FROM gcw_qa_rounds WHERE enabled=1 UNION SELECT DISTINCT YEAR(created_at) FROM gcw_questions WHERE round_id IS NULL ORDER BY year DESC",
        Integer.class
      )
    );
  }

  private void visible(Map<String, Object> q) {
    boolean own = uid().equals(q.get("user_id"));
    if (
      Maps.flag(q.get("withdrawn"))
        ? !own
        : !own && !"public".equals(q.get("visibility"))
    ) throw ApiException.notFound("qa_not_found", "答疑内容不存在或不可访问。");
    if (
      q.get("round_id") != null &&
      !Maps.flag(round(Maps.longValue(q.get("round_id")), false).get("enabled"))
    ) throw ApiException.notFound("qa_not_found", "答疑尚未开放查看。");
  }

  public Map<String, Object> questionDetail(long id) {
    member.requireActiveMember();
    var q = question(id, false);
    visible(q);
    return questionView(q, false, true);
  }

  public Map<String, Object> questions(
    Long roundId,
    boolean mine,
    Integer legacyYear,
    String search,
    int page
  ) {
    member.requireActiveMember();
    int p = Math.max(1, page);
    var args = new ArrayList<Object>();
    String where = " WHERE ";
    if (mine) {
      where += "q.user_id=?";
      args.add(uid());
    } else {
      where += "q.withdrawn=0 AND (q.visibility='public' OR q.user_id=?)";
      args.add(uid());
    }
    where +=
      " AND (q.round_id IS NULL OR EXISTS(SELECT 1 FROM gcw_qa_rounds r WHERE r.id=q.round_id AND r.enabled=1))";
    if (roundId != null) {
      if (
        !Maps.flag(round(roundId, false).get("enabled"))
      ) throw ApiException.notFound("qa_not_found", "答疑尚未开放查看。");
      where += " AND q.round_id=?";
      args.add(roundId);
    } else if (!mine) {
      where += " AND q.round_id IS NULL";
      if (legacyYear != null) {
        where += " AND YEAR(q.created_at)=?";
        args.add(legacyYear);
      }
    }
    String query = Maps.text(search).trim();
    if (!query.isEmpty()) {
      where += " AND q.body LIKE ?";
      args.add("%" + query + "%");
    }
    args.add((p - 1) * 20);
    var rows = db.queryForList(
      "SELECT q.*,p.display_name,p.avatar FROM gcw_questions q LEFT JOIN gcw_profiles p ON p.user_id=q.user_id" +
        where +
        " ORDER BY q.created_at DESC,q.id DESC LIMIT 21 OFFSET ?",
      args.toArray()
    );
    return Maps.map(
      "items",
      rows
        .stream()
        .limit(20)
        .map(q -> questionView(q, false, false))
        .toList(),
      "hasMore",
      rows.size() > 20,
      "page",
      p
    );
  }

  private Map<String, Object> questionView(
    Map<String, Object> q,
    boolean admin,
    boolean full
  ) {
    long id = Maps.longValue(q.get("id"));
    boolean own = uid().equals(q.get("user_id"));
    var out = Maps.map(
      "id",
      id,
      "roundId",
      q.get("round_id"),
      "name",
      Maps.keep(
        q.get("display_name"),
        q.get("author_name") == null ? "会员" : Maps.text(q.get("author_name"))
      ),
      "mine",
      own,
      "public",
      "public".equals(q.get("visibility")),
      "visibility",
      q.get("visibility"),
      "summary",
      Maps.keep(q.get("problem"), Maps.text(q.get("body"))),
      "status",
      Maps.flag(q.get("withdrawn")) ? "已撤回" : q.get("status"),
      "withdrawn",
      Maps.flag(q.get("withdrawn")),
      "version",
      q.get("version"),
      "createdAt",
      Maps.dateValue(q.get("created_at")),
      "sortOrder",
      q.get("sort_order")
    );
    String avatar = Maps.text(q.get("avatar"));
    if (!avatar.isBlank()) out.put("avatarUrl", member.avatarPublicUrl(avatar));
    if (full || admin) {
      for (String k : List.of(
        "situation",
        "problem",
        "action_text",
        "help_text",
        "body"
      ))
        out.put(Maps.camelKey(k), q.get(k));
    }
    if (q.get("round_id") != null) {
      var r = round(Maps.longValue(q.get("round_id")), false);
      out.put("roundTitle", r.get("title"));
      out.put(
        "canEdit",
        own && !Maps.flag(q.get("withdrawn")) && collecting(r, now())
      );
    } else out.put("roundTitle", "历史未分期");
    var answers = db.queryForList(
      "SELECT * FROM gcw_qa_materials WHERE question_id=? AND kind='answer'" +
        (admin ? "" : " AND state='published'") +
        " ORDER BY id DESC",
      id
    );
    boolean legacyAnswered =
      q.get("round_id") == null &&
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_answers WHERE question_id=? AND is_team=1",
        Long.class,
        id
      ) > 0;
    out.put(
      "answerReady",
      legacyAnswered ||
        answers.stream().anyMatch(a -> "published".equals(a.get("state")))
    );
    out.put(
      "canFeedback",
      own && answers.stream().anyMatch(a -> "published".equals(a.get("state")))
    );
    if (full || admin) {
      out.put("answers", answers.stream().map(this::materialView).toList());
      out.put(
        "replies",
        Maps.camelList(
          db.queryForList(
            "SELECT a.id,COALESCE(p.display_name,a.author_name) AS name,a.body,a.is_team AS team,a.created_at FROM gcw_answers a LEFT JOIN gcw_profiles p ON p.user_id=a.user_id WHERE a.question_id=? ORDER BY a.created_at",
            id
          )
        )
      );
    }
    if (own || admin) {
      var f = db.queryForList(
        "SELECT inspired,try_it FROM gcw_qa_feedback WHERE question_id=?",
        id
      );
      out.put(
        "feedback",
        f.isEmpty()
          ? Maps.map("inspired", false, "tryIt", false)
          : Maps.map(
              "inspired",
              Maps.flag(f.getFirst().get("inspired")),
              "tryIt",
              Maps.flag(f.getFirst().get("try_it"))
            )
      );
    }
    return out;
  }

  @Transactional
  public Map<String, Object> submit(Map<String, Object> input) {
    lockChanges();
    member.requireActiveMember();
    Long rid = Maps.longValue(input.get("roundId"));
    if (rid == null) throw invalid("请在当前答疑期使用 SPAH 表单提交。");
    var r = round(rid, true);
    if (!collecting(r, now())) throw invalid(
      "当前不在提问时间内，或本期已结束。"
    );
    String s = text(input.get("situation"), 2000, true),
      p = text(input.get("problem"), 2000, true),
      a = text(input.get("actionText"), 2000, false),
      h = text(input.get("helpText"), 2000, true);
    String vis = Maps.keep(input.get("visibility"), "private");
    if (!List.of("private", "public").contains(vis)) throw invalid(
      "请选择有效的可见范围。"
    );
    var existing = db.queryForList(
      "SELECT * FROM gcw_questions WHERE round_id=? AND user_id=? FOR UPDATE",
      rid,
      uid()
    );
    String body =
      "S · 背景\n" +
      s +
      "\n\nP · 问题\n" +
      p +
      "\n\nA · 尝试\n" +
      a +
      "\n\nH · 期待\n" +
      h;
    long id;
    if (existing.isEmpty()) {
      if (Maps.integer(input.get("version"), 0) != 0) throw conflict();
      if (count(rid) >= Maps.integer(r.get("capacity"), 10)) throw invalid(
        "本期名额已满，内容已保留在草稿。"
      );
      id = insert(
        "INSERT INTO gcw_questions(user_id,author_name,body,visibility,week_start,round_id,situation,problem,action_text,help_text) VALUES(?,?,?,?,?,?,?,?,?,?)",
        uid(),
        member.displayName(),
        body,
        vis,
        now().toLocalDate().with(java.time.DayOfWeek.MONDAY),
        rid,
        s,
        p,
        a,
        h
      );
    } else {
      var q = existing.getFirst();
      if (
        Maps.integer(input.get("version"), 0) !=
        Maps.integer(q.get("version"), 1)
      ) throw conflict();
      if (
        Maps.flag(q.get("withdrawn")) &&
        count(rid) >= Maps.integer(r.get("capacity"), 10)
      ) throw invalid("本期名额已满，无法重新提交。");
      id = Maps.longValue(q.get("id"));
      invalidateAnswer(q);
      db.update(
        "UPDATE gcw_questions SET body=?,visibility=?,situation=?,problem=?,action_text=?,help_text=?,withdrawn=0,version=version+1,updated_at=NOW(3) WHERE id=?",
        body,
        vis,
        s,
        p,
        a,
        h,
        id
      );
    }
    var out = Maps.map(
      "ok",
      true,
      "id",
      id,
      "question",
      questionView(question(id, false), false, true)
    );
    out.putAll(growth.award(uid(), "question", String.valueOf(id)));
    return out;
  }

  @Transactional
  public Map<String, Object> withdraw(long id, int version) {
    lockChanges();
    member.requireActiveMember();
    var first = question(id, false);
    if (first.get("round_id") == null) throw invalid("历史提问不支持撤回。");
    var r = round(Maps.longValue(first.get("round_id")), true);
    var q = question(id, true);
    if (!uid().equals(q.get("user_id"))) throw ApiException.forbidden(
      "forbidden",
      "只能撤回自己的提问。"
    );
    if (Maps.flag(q.get("withdrawn"))) return Maps.map("ok", true);
    if (!collecting(r, now())) throw invalid("本期已截止，不能撤回。");
    if (version != Maps.integer(q.get("version"), 1)) throw conflict();
    invalidateAnswer(q);
    db.update(
      "UPDATE gcw_questions SET withdrawn=1,version=version+1,updated_at=NOW(3) WHERE id=?",
      id
    );
    return Maps.map("ok", true);
  }

  @Transactional
  public Map<String, Object> feedback(long id, Map<String, Object> input) {
    lockChanges();
    member.requireActiveMember();
    var q = question(id, true);
    visible(q);
    if (!uid().equals(q.get("user_id"))) throw ApiException.forbidden(
      "forbidden",
      "只有提问本人可以反馈。"
    );
    if (
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_qa_materials WHERE question_id=? AND kind='answer' AND state='published'",
        Long.class,
        id
      ) == 0
    ) throw invalid("回答尚未发布。");
    db.update(
      "INSERT INTO gcw_qa_feedback(question_id,user_id,inspired,try_it) VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE inspired=VALUES(inspired),try_it=VALUES(try_it)",
      id,
      uid(),
      Maps.boolInt(Maps.flag(input.get("inspired"))),
      Maps.boolInt(Maps.flag(input.get("tryIt")))
    );
    return questionView(q, false, true);
  }

  public List<Map<String, Object>> adminRounds(Integer year) {
    manage();
    String sql =
      "SELECT r.*,c.current_round_id=r.id AS is_current FROM gcw_qa_rounds r CROSS JOIN gcw_qa_control c";
    return (
      year == null
        ? db.queryForList(sql + " ORDER BY year DESC,issue DESC")
        : db.queryForList(sql + " WHERE year=? ORDER BY issue DESC", year)
    )
      .stream()
      .map(r -> roundView(r, true))
      .toList();
  }

  public Map<String, Object> adminDetail(long id) {
    manage();
    return roundView(round(id, false), true);
  }

  public Map<String, Object> adminMaterial(long id) {
    manage();
    return materialView(material(id, false));
  }

  public List<Map<String, Object>> adminQuestions(Long rid) {
    manage();
    var rows =
      rid == null
        ? db.queryForList(
            "SELECT * FROM gcw_questions WHERE round_id IS NULL ORDER BY created_at DESC"
          )
        : db.queryForList(
            "SELECT * FROM gcw_questions WHERE round_id=? ORDER BY sort_order,id",
            rid
          );
    return rows
      .stream()
      .map(q -> questionView(q, true, true))
      .toList();
  }

  public Map<String, Object> adminQuestionsPage(
    Long rid,
    int page,
    String scope,
    String query
  ) {
    manage();
    var args = new ArrayList<Object>();
    String where =
      rid == null ? " WHERE q.round_id IS NULL" : " WHERE q.round_id=?";
    if (rid != null) args.add(rid);
    String answered =
      "(EXISTS(SELECT 1 FROM gcw_qa_materials m WHERE m.question_id=q.id AND m.kind='answer' AND m.state='published') OR (q.round_id IS NULL AND EXISTS(SELECT 1 FROM gcw_answers a WHERE a.question_id=q.id AND a.is_team=1)))";
    where += switch (Maps.text(scope)) {
      case "公开" -> " AND q.visibility='public'";
      case "隐私" -> " AND q.visibility='private'";
      case "已撤回" -> " AND q.withdrawn=1";
      case "待整理" -> " AND q.withdrawn=0 AND NOT " + answered;
      case "已回答" -> " AND q.withdrawn=0 AND " + answered;
      default -> "";
    };
    if (!Maps.text(query).isBlank()) {
      where += " AND (q.body LIKE ? OR p.display_name LIKE ?)";
      String term = "%" + text(query, 200, false) + "%";
      args.add(term);
      args.add(term);
    }
    int p = Math.max(1, page);
    args.add((p - 1) * 20);
    var rows = db.queryForList(
      "SELECT q.*,p.display_name,p.avatar FROM gcw_questions q LEFT JOIN gcw_profiles p ON p.user_id=q.user_id" +
        where +
        " ORDER BY q.sort_order,q.id LIMIT 21 OFFSET ?",
      args.toArray()
    );
    var totals =
      rid == null
        ? db.queryForMap(
            "SELECT COALESCE(SUM(inspired),0) AS inspired,COALESCE(SUM(try_it),0) AS tryIt FROM gcw_qa_feedback f JOIN gcw_questions q ON q.id=f.question_id WHERE q.round_id IS NULL"
          )
        : db.queryForMap(
            "SELECT COALESCE(SUM(inspired),0) AS inspired,COALESCE(SUM(try_it),0) AS tryIt FROM gcw_qa_feedback f JOIN gcw_questions q ON q.id=f.question_id WHERE q.round_id=?",
            rid
          );
    return Maps.map(
      "items",
      rows
        .stream()
        .limit(20)
        .map(q -> questionView(q, true, true))
        .toList(),
      "hasMore",
      rows.size() > 20,
      "page",
      p,
      "feedbackTotals",
      totals
    );
  }

  @Transactional
  public Map<String, Object> saveRound(Map<String, Object> in) {
    lockChanges();
    manage();
    db.queryForList("SELECT * FROM gcw_qa_control WHERE id=1 FOR UPDATE");
    Long id = Maps.longValue(in.get("id"));
    var previous = id == null ? null : round(id, true);
    if (
      previous != null &&
      Maps.integer(in.get("version"), 0) !=
        Maps.integer(previous.get("version"), 1)
    ) throw conflict();
    int year = Maps.integer(in.get("year"), 0),
      issue = Maps.integer(in.get("issue"), 0),
      capacity = Maps.integer(in.get("capacity"), 10);
    if (
      year < 2000 ||
      year > 2200 ||
      issue < 1 ||
      issue > 9999 ||
      capacity < 1 ||
      capacity > 10000
    ) throw invalid("年份、期号或名额不正确。");
    if (
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_qa_rounds WHERE year=? AND issue=? AND (? IS NULL OR id<>?)",
        Long.class,
        year,
        issue,
        id,
        id
      ) > 0
    ) throw invalid("同一年份的期号已存在，请修改期号。");
    var opens = inputTime(in.get("opensAt"), true);
    var closes = inputTime(in.get("closesAt"), true);
    var start = inputTime(in.get("liveStartsAt"), false);
    var end = inputTime(in.get("liveEndsAt"), false);
    if (
      !closes.isAfter(opens) ||
      (start != null && start.isBefore(closes)) ||
      (start == null) != (end == null) ||
      (start != null && !end.isAfter(start))
    ) throw invalid("请检查开放、截止及直播时间顺序。");
    if (id != null && capacity < count(id)) throw invalid(
      "名额不能少于已提交人数。"
    );
    String title = text(in.get("title"), 255, true),
      desc = text(in.get("description"), 5000, false),
      meeting = com.growthclub.media.CourseMedia.externalUrl(
        Maps.text(in.get("meetingUrl"))
      ),
      number = text(in.get("meetingNumber"), 128, false),
      reason = text(in.get("cancelReason"), 1000, false);
    int enabled = Maps.boolInt(Maps.flag(in.get("enabled"))),
      closed = Maps.boolInt(Maps.flag(in.get("closed"))),
      cancelled = Maps.boolInt(Maps.flag(in.get("cancelled"))),
      archived = Maps.boolInt(Maps.flag(in.get("archived")));
    if (cancelled == 1 && reason.isBlank()) throw invalid("请填写取消说明。");
    if (id == null) id = insert(
      "INSERT INTO gcw_qa_rounds(year,issue,title,description,opens_at,closes_at,live_starts_at,live_ends_at,meeting_url,meeting_number,capacity,enabled,closed,cancelled,archived,cancel_reason,created_by) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
      year,
      issue,
      title,
      desc,
      opens,
      closes,
      start,
      end,
      meeting,
      number,
      capacity,
      enabled,
      closed,
      cancelled,
      archived,
      reason,
      uid()
    );
    else db.update(
      "UPDATE gcw_qa_rounds SET year=?,issue=?,title=?,description=?,opens_at=?,closes_at=?,live_starts_at=?,live_ends_at=?,meeting_url=?,meeting_number=?,capacity=?,enabled=?,closed=?,cancelled=?,archived=?,cancel_reason=?,version=version+1 WHERE id=?",
      year,
      issue,
      title,
      desc,
      opens,
      closes,
      start,
      end,
      meeting,
      number,
      capacity,
      enabled,
      closed,
      cancelled,
      archived,
      reason,
      id
    );
    if (Maps.flag(in.get("isCurrent")) && enabled == 0) throw invalid(
      "当前展示期必须启用。"
    );
    if (Maps.flag(in.get("isCurrent"))) db.update(
      "UPDATE gcw_qa_control SET current_round_id=? WHERE id=1",
      id
    );
    else db.update(
      "UPDATE gcw_qa_control SET current_round_id=NULL WHERE id=1 AND current_round_id=?",
      id
    );
    if (
      (previous == null ||
        !Objects.equals(previous.get("meeting_url"), meeting) ||
        !Objects.equals(previous.get("meeting_number"), number) ||
        !Objects.equals(time(previous.get("live_starts_at")), start) ||
        !Objects.equals(time(previous.get("live_ends_at")), end) ||
        !Maps.flag(previous.get("enabled"))) &&
      enabled == 1 &&
      start != null
    ) event(
      "live:" +
        id +
        ":" +
        (previous == null ? 1 : Maps.integer(previous.get("version"), 1) + 1),
      id,
      null,
      "答疑直播安排已更新",
      "qa_round",
      id
    );
    if (
      cancelled == 1 &&
      (previous == null || !Maps.flag(previous.get("cancelled")))
    ) for (var u : db.queryForList(
      "SELECT user_id FROM gcw_questions WHERE round_id=? AND withdrawn=0",
      id
    ))
      event(
        "cancel:" + id + ":" + u.get("user_id"),
        id,
        Maps.text(u.get("user_id")),
        "本期答疑已取消",
        "qa_round",
        id
      );
    log(
      "save_round",
      id,
      Maps.map(
        "capacity",
        capacity,
        "enabled",
        enabled,
        "cancelled",
        cancelled,
        "opensAt",
        opens.toString(),
        "closesAt",
        closes.toString(),
        "liveStartsAt",
        start == null ? null : start.toString(),
        "liveEndsAt",
        end == null ? null : end.toString(),
        "isCurrent",
        Maps.flag(in.get("isCurrent")),
        "closed", closed,
        "archived", archived,
        "cancelReason", reason
      )
    );
    return roundView(round(id, false), true);
  }

  private void log(String action, long id, Object detail) {
    audit.logRequired(
      uid(),
      member.displayName(),
      action,
      "gcw_qa",
      String.valueOf(id),
      detail
    );
  }

  @Transactional
  public Map<String, Object> organize(long id, Map<String, Object> input) {
    lockChanges();
    manage();
    var q = question(id, true);
    String status = Maps.keep(input.get("status"), Maps.text(q.get("status")));
    if (
      !List.of("已提交", "待筛选", "已入选", "暂缓").contains(status) &&
      !status.equals(q.get("status"))
    ) throw invalid("请通过正式回答发布操作标记已回答。");
    db.update(
      "UPDATE gcw_questions SET status=?,sort_order=? WHERE id=?",
      status,
      Maps.integer(input.get("sortOrder"), 0),
      id
    );
    log("organize_question", id, Maps.map("status", status, "sortOrder", Maps.integer(input.get("sortOrder"), 0)));
    return Maps.map("ok", true);
  }

  private List<Map<String, Object>> materialSummaries(long rid) {
    return Maps.camelList(
      db.queryForList(
        "SELECT id,kind,state,revision,published_at FROM gcw_qa_materials WHERE round_id=? AND kind IN ('replay','transcript') AND state='published' AND EXISTS(SELECT 1 FROM gcw_qa_rounds WHERE id=? AND cancelled=0) ORDER BY id DESC",
        rid,
        rid
      )
    );
  }

  private List<Map<String, Object>> adminMaterialSummaries(long rid) {
    return Maps.camelList(
      db.queryForList(
        "SELECT id,kind,question_id,state,revision,published_at FROM gcw_qa_materials WHERE round_id=? AND kind<>'answer' ORDER BY id DESC",
        rid
      )
    );
  }

  private List<Map<String, Object>> materials(long rid, boolean admin) {
    return db
      .queryForList(
        "SELECT * FROM gcw_qa_materials WHERE round_id=? AND kind<>'answer'" +
          (admin ? "" : " AND kind<>'internal' AND state='published'") +
          " ORDER BY id DESC",
        rid
      )
      .stream()
      .map(this::materialView)
      .toList();
  }

  private Map<String, Object> materialView(Map<String, Object> m) {
    return Maps.map(
      "id",
      m.get("id"),
      "kind",
      m.get("kind"),
      "questionId",
      m.get("question_id"),
      "state",
      m.get("state"),
      "revision",
      m.get("revision"),
      "payload",
      payload(m),
      "publishedAt",
      Maps.dateValue(m.get("published_at"))
    );
  }

  @Transactional
  public Map<String, Object> saveMaterial(Long rid, Map<String, Object> in) {
    lockChanges();
    manage();
    Long qid = Maps.longValue(in.get("questionId"));
    String kind = Maps.text(in.get("kind"));
    if (
      !List.of("internal", "transcript", "replay", "answer").contains(kind)
    ) throw invalid("资料类型不正确。");
    if (!"answer".equals(kind) && qid != null) throw invalid(
      "公共资料不能关联单个问题。"
    );
    if (rid != null) round(rid, true);
    if ("answer".equals(kind)) {
      if (qid == null) throw invalid("请选择问题。");
      var q = question(qid, true);
      if (
        !Objects.equals(rid, Maps.longValue(q.get("round_id"))) ||
        Maps.flag(q.get("withdrawn"))
      ) throw invalid("问题不属于本期或已撤回。");
    } else if (rid == null) throw invalid("请选择答疑期。");
    Map<String, Object> p = new LinkedHashMap<>();
    if ("replay".equals(kind)) {
      String source = Maps.text(in.get("sourceType"));
      if (!List.of("EXTERNAL", "UPLOAD").contains(source)) throw invalid(
        "请选择视频来源。"
      );
      p.put("sourceType", source);
      p.put(
        "url",
        "EXTERNAL".equals(source)
          ? com.growthclub.media.CourseMedia.externalUrl(
              text(in.get("url"), 1024, true)
            )
          : ""
      );
      p.put(
        "mediaAssetId",
        "UPLOAD".equals(source) ? text(in.get("mediaAssetId"), 36, true) : null
      );
      if ("UPLOAD".equals(source)) requireAsset(
        Maps.text(p.get("mediaAssetId"))
      );
    } else {
      p.put(
        "text",
        text(in.get("text"), "answer".equals(kind) ? 50000 : 500000, true)
      );
      if ("answer".equals(kind)) {
        p.put("sourceExcerpt", text(in.get("sourceExcerpt"), 10000, false));
        int pos = Maps.integer(in.get("videoSeconds"), 0);
        if (pos < 0) throw invalid("视频时间点不能为负数。");
        p.put("videoSeconds", pos);
      }
    }
    int revision = db.queryForObject(
      "SELECT COALESCE(MAX(revision),0)+1 FROM gcw_qa_materials WHERE kind=? AND round_id <=> ? AND question_id <=> ?",
      Integer.class,
      kind,
      rid,
      qid
    );
    long id = insert(
      "INSERT INTO gcw_qa_materials(round_id,question_id,kind,payload,revision,created_by) VALUES(?,?,?,?,?,?)",
      rid,
      qid,
      kind,
      write(p),
      revision,
      uid()
    );
    log("save_material", id, Maps.map("kind", kind, "revision", revision));
    return materialView(material(id, false));
  }

  public void requireAsset(String id) {
    manage();
    var a = one(
      "SELECT a.*,b.storage_path AS object_key,b.storage_location_id FROM gcw_media_assets a JOIN gcw_files f ON f.id=a.file_id JOIN gcw_file_blobs b ON b.id=f.blob_id WHERE a.id=? AND a.status='READY'",
      id
    );
    String owner = com.growthclub.media.QaMedia.owner();
    boolean attached =
      db.queryForObject(
        "SELECT COUNT(*) FROM gcw_qa_materials WHERE kind='replay' AND JSON_UNQUOTE(JSON_EXTRACT(payload,'$.mediaAssetId'))=?",
        Long.class,
        id
      ) > 0;
    if (
      !owner.equals(a.get("owner_id")) && !attached
    ) throw ApiException.forbidden(
      "forbidden",
      "不能使用其他账号未关联的媒体。"
    );
    if (
      !locations
        .get(Maps.text(a.get("storage_location_id")))
        .readable(Maps.text(a.get("object_key")))
    ) throw ApiException.notFound(
      "media_missing",
      "视频文件暂不可用，不能保存或发布。"
    );
  }

  @Transactional
  public Map<String, Object> review(long id, boolean privacyChecked) {
    lockChanges();
    manage();
    var m = material(id, true);
    if (!List.of("draft", "reviewed").contains(m.get("state"))) throw invalid(
      "只能审核草稿。"
    );
    if (
      List.of("replay", "transcript").contains(m.get("kind")) && !privacyChecked
    ) throw invalid("请确认公开资料已完成隐私检查。");
    db.update(
      "UPDATE gcw_qa_materials SET state='reviewed',reviewed_by=?,reviewed_at=NOW(3) WHERE id=?",
      uid(),
      id
    );
    log("review_material", id, Maps.map("privacyChecked", privacyChecked));
    return materialView(material(id, false));
  }

  @Transactional
  public Map<String, Object> publish(List<Long> ids) {
    lockChanges();
    manage();
    if (ids == null || ids.isEmpty() || ids.size() > 200) throw invalid(
      "请选择要发布的内容。"
    );
    var rows = ids
      .stream()
      .distinct()
      .sorted()
      .map(id -> material(id, true))
      .toList();
    var slots = new HashSet<String>();
    for (var m : rows) {
      if ("internal".equals(m.get("kind"))) throw invalid(
        "内部原稿不能向会员发布。"
      );
      if (
        !List.of("reviewed", "published").contains(m.get("state"))
      ) throw invalid("所有选中内容必须先通过审核。");
      if (
        !slots.add(
          m.get("kind") + ":" + m.get("round_id") + ":" + m.get("question_id")
        )
      ) throw invalid("同一项不能同时发布多个版本。");
      if (m.get("round_id") != null) {
        var r = round(Maps.longValue(m.get("round_id")), true);
        if (
          !Maps.flag(r.get("enabled")) || Maps.flag(r.get("cancelled"))
        ) throw invalid("本期未开放或已取消。");
      }
      if (
        "answer".equals(m.get("kind")) &&
        Maps.flag(
          question(Maps.longValue(m.get("question_id")), true).get("withdrawn")
        )
      ) throw invalid("已撤回的问题不能发布回答。");
      if (
        "replay".equals(m.get("kind")) &&
        "UPLOAD".equals(payload(m).get("sourceType"))
      ) requireAsset(Maps.text(payload(m).get("mediaAssetId")));
    }
    var publicRounds = new TreeSet<Long>();
    var publishedIds = new ArrayList<Long>();
    for (var m : rows) {
      long id = Maps.longValue(m.get("id"));
      if ("published".equals(m.get("state"))) continue;
      db.update(
        "UPDATE gcw_qa_materials SET state='superseded' WHERE kind=? AND round_id <=> ? AND question_id <=> ? AND state='published'",
        m.get("kind"),
        m.get("round_id"),
        m.get("question_id")
      );
      db.update(
        "UPDATE gcw_qa_materials SET state='published',published_at=NOW(3) WHERE id=?",
        id
      );
      publishedIds.add(id);
      if ("answer".equals(m.get("kind"))) {
        long qid = Maps.longValue(m.get("question_id"));
        var q = question(qid, false);
        db.update("UPDATE gcw_questions SET status='已回答' WHERE id=?", qid);
        syncFeed(q, payload(m), true);
        event(
          "answer:" + id,
          m.get("round_id") == null ? null : Maps.longValue(m.get("round_id")),
          Maps.text(q.get("user_id")),
          "你的专属答疑回复已发布",
          "qa_question",
          qid
        );
      } else publicRounds.add(Maps.longValue(m.get("round_id")));
      log("publish_material", id, Maps.map("kind", m.get("kind")));
    }
    for (long rid : publicRounds)
      event(
        "materials:" +
          rid +
          ":" +
          com.growthclub.media.MediaDigests.text(publishedIds.toString()),
        rid,
        null,
        "答疑回放或逐字稿已更新",
        "qa_round",
        rid
      );
    return Maps.map("ok", true);
  }

  @Transactional
  public Map<String, Object> unpublish(long id) {
    lockChanges();
    manage();
    var m = material(id, true);
    if ("published".equals(m.get("state"))) {
      db.update("UPDATE gcw_qa_materials SET state='withdrawn' WHERE id=?", id);
      if ("answer".equals(m.get("kind"))) {
        var q = question(Maps.longValue(m.get("question_id")), true);
        db.update(
          "UPDATE gcw_questions SET status='已提交' WHERE id=?",
          q.get("id")
        );
        syncFeed(q, payload(m), false);
      }
      log("unpublish_material", id, Maps.map("kind", m.get("kind")));
    }
    return Maps.map("ok", true);
  }

  private void invalidateAnswer(Map<String, Object> q) {
    db.update(
      "UPDATE gcw_qa_materials SET state='superseded' WHERE question_id=? AND kind='answer' AND state IN ('draft','reviewed','published')",
      q.get("id")
    );
    db.update("DELETE FROM gcw_qa_feedback WHERE question_id=?", q.get("id"));
    db.update(
      "UPDATE gcw_questions SET status='已提交' WHERE id=?",
      q.get("id")
    );
    syncFeed(q, Map.of(), false);
  }

  private void syncFeed(
    Map<String, Object> q,
    Map<String, Object> p,
    boolean publish
  ) {
    long qid = Maps.longValue(q.get("id"));
    var links = db.queryForList(
      "SELECT post_id FROM gcw_qa_feed WHERE question_id=?",
      qid
    );
    boolean show =
      publish &&
      "public".equals(q.get("visibility")) &&
      !Maps.flag(q.get("withdrawn"));
    if (!show) {
      if (!links.isEmpty()) db.update(
        "UPDATE gcw_posts SET hidden=1 WHERE id=?",
        links.getFirst().get("post_id")
      );
      return;
    }
    String title = Maps.keep(q.get("problem"), Maps.text(q.get("body")));
    if (title.length() > 250) title = title.substring(0, 250);
    String body = Maps.text(p.get("text"));
    if (body.length() > 500) body = body.substring(0, 500) + "…";
    if (links.isEmpty()) {
      long post = insert(
        "INSERT INTO gcw_posts(user_id,owner_name,tag,title,body,visibility,kind) VALUES(?,?,?,?,?,'public','official')",
        q.get("user_id"),
        q.get("author_name"),
        "成长答疑",
        title,
        body
      );
      db.update(
        "INSERT INTO gcw_qa_feed(question_id,post_id) VALUES(?,?)",
        qid,
        post
      );
    } else db.update(
      "UPDATE gcw_posts SET title=?,body=?,hidden=0,updated_at=NOW(3) WHERE id=?",
      title,
      body,
      links.getFirst().get("post_id")
    );
  }

  public Map<String, Object> export(Long rid, boolean archive) {
    manage();
    if (rid == null) throw invalid("请选择答疑期。");
    var r = round(rid, false);
    if (!archive && collecting(r, now())) throw invalid(
      "提问截止后才可导出最终汇总。"
    );
    var rows = db.queryForList(
      "SELECT q.*,COALESCE(p.display_name,q.author_name) AS current_name FROM gcw_questions q LEFT JOIN gcw_profiles p ON p.user_id=q.user_id WHERE q.round_id=? AND q.withdrawn=0 ORDER BY q.sort_order,q.id",
      rid
    );
    StringBuilder s = new StringBuilder(
      "# " + r.get("title") + "\n\n内部资料 · 仅授权答疑团队使用\n\n"
    );
    s.append("- 期次：")
      .append(r.get("year"))
      .append(" 年第 ")
      .append(r.get("issue"))
      .append(" 期\n")
      .append("- 开放时间（北京时间）：")
      .append(r.get("opens_at"))
      .append("\n")
      .append("- 截止时间（北京时间）：")
      .append(r.get("closes_at"))
      .append("\n")
      .append("- 直播时间（北京时间）：")
      .append(Objects.toString(r.get("live_starts_at"), "待安排"))
      .append(" 至 ")
      .append(Objects.toString(r.get("live_ends_at"), "待安排"))
      .append("\n")
      .append("- 名额：")
      .append(rows.size())
      .append(" / ")
      .append(r.get("capacity"))
      .append("\n\n");
    for (String visibility : List.of("public", "private")) {
      s.append("## ")
        .append(
          visibility.equals("private") ? "隐私问题（不得直接公开）" : "公开问题"
        )
        .append("\n\n");
      for (var q : rows)
        if (visibility.equals(q.get("visibility"))) {
          s.append("### #")
            .append(q.get("id"))
            .append(" · ")
            .append(q.get("current_name"))
            .append(" · ")
            .append(q.get("status"))
            .append("\n\n")
            .append("- 讲解顺序：")
            .append(q.get("sort_order"))
            .append("\n- 可见范围：")
            .append(visibility.equals("private") ? "隐私" : "公开")
            .append("\n\n")
            .append(q.get("body"))
            .append("\n\n");
          if (archive) for (var m : db.queryForList(
            "SELECT * FROM gcw_qa_materials WHERE question_id=? AND kind='answer' AND state='published'",
            q.get("id")
          ))
            s.append("**正式回答**\n\n")
              .append(payload(m).get("text"))
              .append("\n\n");
        }
    }
    if (archive) {
      s.append("## 内部逐字稿\n\n");
      var originals = db.queryForList(
        "SELECT * FROM gcw_qa_materials WHERE round_id=? AND kind='internal' ORDER BY id DESC LIMIT 1",
        rid
      );
      if (!originals.isEmpty()) s.append(
        payload(originals.getFirst()).get("text")
      );
    }
    return Maps.map(
      "filename",
      "成长答疑-" +
        r.get("year") +
        "-" +
        r.get("issue") +
        (archive ? "-归档" : "-问题汇总") +
        ".md",
      "content",
      s.toString()
    );
  }

  private void event(
    String key,
    Long rid,
    String user,
    String title,
    String type,
    long target
  ) {
    db.update(
      "INSERT IGNORE INTO gcw_qa_events(event_key,round_id,target_user_id,title,target_type,target_id) VALUES(?,?,?,?,?,?)",
      key,
      rid,
      user,
      title,
      type,
      String.valueOf(target)
    );
  }

  @Transactional
  public void dispatch() {
    lockChanges();
    for (var r : db.queryForList(
      "SELECT * FROM gcw_qa_rounds WHERE enabled=1 AND cancelled=0 AND archived=0 AND closed=0 AND opens_at<=CONVERT_TZ(UTC_TIMESTAMP(3),'+00:00','+08:00') AND closes_at>CONVERT_TZ(UTC_TIMESTAMP(3),'+00:00','+08:00')"
    ))
      event(
        "open:" + r.get("id"),
        Maps.longValue(r.get("id")),
        null,
        "新一期成长答疑开放提问",
        "qa_round",
        Maps.longValue(r.get("id"))
      );
    for (var e : db.queryForList(
      "SELECT * FROM gcw_qa_events WHERE delivered=0 ORDER BY id LIMIT 50 FOR UPDATE SKIP LOCKED"
    )) {
      String base =
        "INSERT INTO gcw_notifications(user_id,title,body,kind,target_type,target_id) ";
      String kind = "qa_event_" + e.get("id");
      if (e.get("target_user_id") == null) db.update(
        base +
          "SELECT user_id,?,'点击查看答疑详情',?,?,? FROM gcw_profiles WHERE status='active'",
        e.get("title"),
        kind,
        e.get("target_type"),
        e.get("target_id")
      );
      else db.update(
        base +
          "SELECT user_id,?,'点击查看答疑详情',?,?,? FROM gcw_profiles WHERE user_id=? AND status='active'",
        e.get("title"),
        kind,
        e.get("target_type"),
        e.get("target_id"),
        e.get("target_user_id")
      );
      db.update("UPDATE gcw_qa_events SET delivered=1 WHERE id=?", e.get("id"));
    }
  }
}
