package com.growthclub.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.Map;

@Mapper
public interface GrowthMapper {
  @Select("SELECT kind,points,daily_cap,enabled,description FROM gcw_growth_rules WHERE kind=#{kind}")
  Map<String,Object> findRule(@Param("kind") String kind);
  @Select("SELECT `key`,name,description,icon,hidden,condition_kind,condition_value,sort_order,enabled FROM gcw_badges WHERE enabled=1 ORDER BY sort_order,`key`")
  List<Map<String,Object>> listBadges();
  @Select("SELECT COUNT(*) FROM gcw_learning_progress WHERE user_id=#{userId} AND course_id=#{refId}")
  int countCourse(@Param("userId") String userId, @Param("refId") long refId);
  @Select("SELECT COUNT(*) FROM gcw_posts WHERE id=#{refId} AND user_id=#{userId} AND kind=#{kind}")
  int countPost(@Param("userId") String userId, @Param("refId") long refId, @Param("kind") String kind);
  @Select("SELECT COUNT(*) FROM gcw_post_comments c JOIN gcw_posts p ON p.id=c.post_id WHERE c.user_id=#{userId} AND c.post_id=#{refId} AND p.user_id<>#{userId}")
  int countReplyEvent(@Param("userId") String userId, @Param("refId") long refId);
  @Select("SELECT COUNT(*) FROM gcw_weekly_reviews WHERE user_id=#{userId} AND week_start=#{refId} AND JSON_LENGTH(answers)>0")
  int countReviewEvent(@Param("userId") String userId, @Param("refId") String refId);
  @Select("SELECT COUNT(*) FROM gcw_questions WHERE id=#{refId} AND user_id=#{userId}")
  int countQuestionEvent(@Param("userId") String userId, @Param("refId") long refId);
  @Select("SELECT COUNT(*) FROM gcw_points_ledger WHERE user_id=#{userId} AND kind=#{kind} AND ref_id=#{refId}")
  int countLedgerEvent(@Param("userId") String userId, @Param("kind") String kind, @Param("refId") String refId);
  @Select("SELECT COUNT(*) FROM gcw_points_ledger WHERE user_id=#{userId} AND kind=#{kind} AND day=CURRENT_DATE() AND points>0")
  int countTodayPositive(@Param("userId") String userId, @Param("kind") String kind);
  @Insert("INSERT IGNORE INTO gcw_points_ledger(user_id,kind,ref_id,points,day) VALUES(#{userId},#{kind},#{refId},#{points},CURRENT_DATE())")
  int insertLedger(@Param("userId") String userId, @Param("kind") String kind, @Param("refId") String refId, @Param("points") int points);
  @Insert("INSERT IGNORE INTO gcw_activity_log(user_id,kind,ref_id) VALUES(#{userId},#{kind},#{refId})")
  int insertActivity(@Param("userId") String userId, @Param("kind") String kind, @Param("refId") String refId);
  @Select("SELECT COUNT(*) FROM gcw_points_ledger WHERE user_id=#{userId} AND kind=#{kind}")
  int countLedgerKind(@Param("userId") String userId, @Param("kind") String kind);
  @Select("SELECT COUNT(DISTINCT p.user_id) FROM gcw_points_ledger l JOIN gcw_posts p ON p.id=l.ref_id WHERE l.user_id=#{userId} AND l.kind='reply' AND p.user_id<>#{userId}")
  int countDistinctReplies(@Param("userId") String userId);
  @Select("SELECT archive FROM gcw_profiles WHERE user_id=#{userId}")
  String findArchiveJson(@Param("userId") String userId);
  @Select("SELECT COUNT(*) FROM gcw_user_badges WHERE user_id=#{userId} AND badge_key=#{badgeKey}")
  int countUserBadge(@Param("userId") String userId, @Param("badgeKey") String badgeKey);
  @Select("SELECT COUNT(*) FROM gcw_badge_boxes WHERE user_id=#{userId} AND badge_key=#{badgeKey}")
  int countBadgeBox(@Param("userId") String userId, @Param("badgeKey") String badgeKey);
  @Insert("INSERT IGNORE INTO gcw_user_badges(user_id,badge_key) VALUES(#{userId},#{badgeKey})")
  int insertUserBadge(@Param("userId") String userId, @Param("badgeKey") String badgeKey);
  @Insert("INSERT IGNORE INTO gcw_badge_boxes(user_id,badge_key) VALUES(#{userId},#{badgeKey})")
  int insertBadgeBox(@Param("userId") String userId, @Param("badgeKey") String badgeKey);
  @Select("SELECT CNT FROM (SELECT 1 AS CNT) X")
  Integer health();
}
