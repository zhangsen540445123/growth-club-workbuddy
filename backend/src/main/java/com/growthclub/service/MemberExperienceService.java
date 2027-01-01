package com.growthclub.service;

import com.growthclub.common.Maps;
import com.growthclub.security.SecurityUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class MemberExperienceService {
  private final MemberService member;
  private final JdbcTemplate jdbc;
  private final AuditService audit;
  public MemberExperienceService(MemberService member,JdbcTemplate jdbc,AuditService audit){this.member=member;this.jdbc=jdbc;this.audit=audit;}

  public Map<String,Object> enrichState(Map<String,Object> state){
    member.requireActiveMember();
    state.put("feedBadge",feedBadge());
    Map<String,Object> next=continueLearning();state.put("continueCourse",next.get("course"));
    state.put("courseStats",courseStats(next));
    return state;
  }
  public Map<String,Object> feedBadge(){
    member.requireActiveMember();String uid=member.currentUserId();
    var row=jdbc.queryForMap("SELECT COALESCE(p.hide_feed_badge,0) AS hide,COALESCE(p.last_seen_feed_at,NOW(3)-INTERVAL 7 DAY) AS since FROM (SELECT ? AS uid) u LEFT JOIN gcw_user_prefs p ON p.user_id=u.uid",uid);
    long n=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_posts p WHERE p.visibility='public' AND p.hidden=0 AND p.created_at>? AND p.created_at<=NOW(3) AND p.user_id<>? AND NOT EXISTS(SELECT 1 FROM gcw_qa_feed f JOIN gcw_questions q ON q.id=f.question_id WHERE f.post_id=p.id AND (q.visibility<>'public' OR q.withdrawn=1 OR EXISTS(SELECT 1 FROM gcw_qa_rounds r WHERE r.id=q.round_id AND (r.enabled=0 OR r.cancelled=1)) OR NOT EXISTS(SELECT 1 FROM gcw_qa_materials m WHERE m.question_id=q.id AND m.kind='answer' AND m.state='published')))",Long.class,row.get("since"),uid);
    return Maps.map("ok",true,"count",n,"total",n,"hide",Maps.flag(row.get("hide")),"since",Maps.dateValue(row.get("since")));
  }
  @Transactional public Map<String,Object> touchFeed(){
    member.requireActiveMember();String uid=member.currentUserId();
    jdbc.update("INSERT INTO gcw_user_prefs(user_id,last_seen_feed_at) VALUES(?,NOW(3)) ON DUPLICATE KEY UPDATE last_seen_feed_at=GREATEST(last_seen_feed_at,VALUES(last_seen_feed_at)),updated_at=NOW(3)",uid);
    log("read_feed",Maps.map("read",true));return feedBadge();
  }
  @Transactional public Map<String,Object> setFeedBadge(boolean hide){
    member.requireActiveMember();String uid=member.currentUserId();
    jdbc.update("INSERT INTO gcw_user_prefs(user_id,hide_feed_badge) VALUES(?,?) ON DUPLICATE KEY UPDATE hide_feed_badge=VALUES(hide_feed_badge),updated_at=NOW(3)",uid,hide);
    log("set_feed_badge",Maps.map("hide",hide));return feedBadge();
  }
  @Transactional public Map<String,Object> updateProfile(String displayName,String avatarPath,String tag,Boolean hideFeedBadge){
    Map<String,Object> result=member.updateMyProfile(displayName,avatarPath,tag);
    if(hideFeedBadge!=null)result.put("feedBadge",setFeedBadge(hideFeedBadge));
    return result;
  }
  private void log(String action,Object detail){
    var actor=SecurityUtils.current();audit.log(actor.id(),actor.displayName(),action,"gcw_user_prefs",actor.id(),detail);
  }
  public Map<String,Object> continueLearning(){
    member.requireActiveMember();
    var rows=jdbc.queryForList("SELECT c.id,c.title,c.month,c.year,v.last_position AS position,v.watched_seconds AS watchedSeconds,v.last_viewed_at AS lastViewedAt FROM gcw_course_views v JOIN gcw_courses c ON c.id=v.course_id AND c.published=1 AND c.deleted_at IS NULL WHERE v.user_id=? AND v.completed=0 AND v.last_position>0 ORDER BY v.last_viewed_at DESC,c.id DESC LIMIT 1",member.currentUserId());
    Map<String,Object> course=rows.isEmpty()?null:Maps.jsonMap(rows.getFirst());
    return Maps.map("ok",true,"course",course);
  }
  public Map<String,Object> courseStats(){member.requireActiveMember();return courseStats(continueLearning());}
  private Map<String,Object> courseStats(Map<String,Object> next){
    String uid=member.currentUserId();
    var courses=jdbc.queryForList("""
      SELECT c.id,c.title,c.month,c.year,c.sort_order AS sortOrder,
        (SELECT COUNT(*) FROM gcw_assignment_templates t WHERE t.course_id=c.id AND t.active=1) AS tasks,
        COALESCE(w.assignmentCount,0) AS assignmentCount,
        COALESCE(w.featuredAssignmentCount,0) AS featuredAssignmentCount,
        COALESCE(w.doneTasks,0) AS doneTasks,
        EXISTS(SELECT 1 FROM gcw_learning_progress l WHERE l.course_id=c.id AND l.user_id=?) AS learned,
        COALESCE(v.completed,0) AS videoCompleted,COALESCE(v.last_position,0) AS position
      FROM gcw_courses c
      LEFT JOIN (
        SELECT p.course_id,
          SUM(CASE WHEN p.visibility='public' THEN 1 ELSE 0 END) AS assignmentCount,
          SUM(CASE WHEN p.visibility='public' AND p.featured=1 THEN 1 ELSE 0 END) AS featuredAssignmentCount,
          SUM(CASE WHEN p.user_id=? THEN 1 ELSE 0 END) AS doneTasks
        FROM gcw_posts p WHERE p.kind='assignment' AND p.hidden=0 GROUP BY p.course_id
      ) w ON w.course_id=c.id
      LEFT JOIN gcw_course_views v ON v.course_id=c.id AND v.user_id=?
      WHERE c.published=1 AND c.deleted_at IS NULL ORDER BY c.sort_order,c.id
      """,uid,uid,uid);
    long learned=0,tasks=0,done=0;
    for(var c:courses){
      boolean manual=Maps.flag(c.get("learned")),video=Maps.flag(c.get("videoCompleted"));
      c.put("learned",manual);c.put("videoCompleted",video);
      if(manual||video)learned++;tasks+=((Number)c.get("tasks")).longValue();done+=((Number)c.get("doneTasks")).longValue();
    }
    Object lastTitle=next.get("course") instanceof Map<?,?> c?c.get("title"):null;
    return Maps.map("ok",true,"courses",courses,"total",courses.size(),"learned",learned,"tasks",tasks,"doneTasks",done,"lastTitle",lastTitle);
  }
}
