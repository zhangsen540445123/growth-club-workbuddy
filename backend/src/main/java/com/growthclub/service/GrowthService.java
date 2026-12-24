package com.growthclub.service;

import com.growthclub.common.JsonSupport;
import com.growthclub.common.Maps;
import com.growthclub.mapper.GrowthMapper;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class GrowthService {
  private final GrowthMapper growthMapper;
  private final JsonSupport json;

  public GrowthService(GrowthMapper growthMapper, JsonSupport json) {
    this.growthMapper = growthMapper; this.json = json;
  }

  /**
   * Port of gcw_award: verify a real event, apply configured points and daily cap,
   * insert idempotently, then evaluate every enabled badge. No client-supplied score is trusted.
   */
  public Map<String,Object> award(String userId, String kind, String refId) {
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("points", 0);
    out.put("badges", new ArrayList<String>());
    out.put("boxes", new ArrayList<String>());
    if (userId == null || userId.isBlank()) { out.put("reason", "login_required"); return out; }
    boolean verified;
    switch (kind) {
      case "course" -> verified = safeLong(refId) != null && growthMapper.countCourse(userId, safeLong(refId)) > 0;
      case "work" -> verified = safeLong(refId) != null && growthMapper.countPost(userId, safeLong(refId), "assignment") > 0;
      case "good" -> verified = safeLong(refId) != null && growthMapper.countPost(userId, safeLong(refId), "goodnews") > 0;
      case "restart" -> verified = safeLong(refId) != null && growthMapper.countPost(userId, safeLong(refId), "restart") > 0;
      case "reply" -> verified = safeLong(refId) != null && growthMapper.countReplyEvent(userId, safeLong(refId)) > 0;
      case "review" -> verified = refId != null && growthMapper.countReviewEvent(userId, refId) > 0;
      case "question" -> verified = safeLong(refId) != null && growthMapper.countQuestionEvent(userId, safeLong(refId)) > 0;
      case "letter", "goals", "vision" -> verified = true;
      default -> throw new IllegalArgumentException("unknown_kind");
    }
    if (!verified) { out.put("reason", "event_not_found"); return out; }
    int points = 0;
    Map<String,Object> rule = growthMapper.findRule(kind);
    if (rule != null) {
      if (Maps.flag(rule.get("enabled"))) points = Maps.integer(rule.get("points"), 0);
      int cap = Maps.integer(rule.get("dailyCap"), Maps.integer(rule.get("daily_cap"), 0));
      if (cap > 0 && growthMapper.countTodayPositive(userId, kind) >= cap) {
        out.put("fresh", false);
        out.put("reason", "daily_cap");
        return out;
      }
    }
    int inserted = growthMapper.insertLedger(userId, kind, refId, points);
    if (inserted > 0) growthMapper.insertActivity(userId, kind, refId);
    List<Map<String,Object>> badges = growthMapper.listBadges();
    List<String> newlyAwarded = new ArrayList<>();
    List<String> newlyBoxed = new ArrayList<>();
    for (Map<String,Object> b : badges) {
      String key = Maps.text(b.get("key"));
      String conditionKind = Maps.text(b.getOrDefault("conditionKind", b.get("condition_kind")));
      int conditionValue = Maps.integer(b.getOrDefault("conditionValue", b.get("condition_value")), 1);
      if (badgeEligible(userId, conditionKind, conditionValue)
        && growthMapper.countUserBadge(userId, key) == 0 && growthMapper.countBadgeBox(userId, key) == 0) {
        if (Maps.flag(b.get("hidden"))) {
          growthMapper.insertBadgeBox(userId, key);
          newlyBoxed.add(key);
        } else {
          growthMapper.insertUserBadge(userId, key);
          newlyAwarded.add(key);
        }
      }
    }
    out.put("points", inserted > 0 ? points : 0);
    out.put("badges", newlyAwarded);
    out.put("boxes", newlyBoxed);
    out.put("fresh", inserted > 0);
    return out;
  }

  public boolean badgeEligible(String userId, String kind, int value) {
    return switch (kind) {
      case "work_count" -> growthMapper.countLedgerKind(userId, "work") >= value;
      case "course_count" -> growthMapper.countLedgerKind(userId, "course") >= value;
      case "good_count" -> growthMapper.countLedgerKind(userId, "good") >= value;
      case "review_count" -> growthMapper.countLedgerKind(userId, "review") >= value;
      case "restart_count" -> growthMapper.countLedgerKind(userId, "restart") >= value;
      case "reply_distinct" -> growthMapper.countDistinctReplies(userId) >= value;
      case "archive_letter" -> {
        Map<String,Object> a = readArchive(growthMapper.findArchiveJson(userId));
        yield !Maps.text(a.get("letter")).isBlank();
      }
      case "archive_goals" -> {
        Map<String,Object> a = readArchive(growthMapper.findArchiveJson(userId));
        Object goals = a.get("goals");
        Object years = a.get("goalsByYear");
        yield years instanceof Map<?,?> m
          ? m.values().stream().anyMatch(v -> v instanceof Collection<?> c && !c.isEmpty())
          : goals instanceof Collection<?> c && !c.isEmpty();
      }
      default -> false;
    };
    }

  @SuppressWarnings("unchecked")
  private Map<String,Object> readArchive(String raw) {
    if (raw == null || raw.isBlank()) return Collections.emptyMap();
    try {
      Object v = json.mapper().readValue(raw, Object.class);
      return v instanceof Map<?,?> ? (Map<String,Object>) v : Collections.emptyMap();
    } catch (Exception e) { return Collections.emptyMap(); }
  }

  private Long safeLong(String s) {
    if (s == null) return null;
    try { return Long.parseLong(s); } catch (Exception e) { return null; }
  }
}
