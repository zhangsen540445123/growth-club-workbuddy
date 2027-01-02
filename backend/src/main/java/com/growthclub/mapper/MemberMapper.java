package com.growthclub.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.Map;

@Mapper
public interface MemberMapper {
  @Select("SELECT user_id, member_no, display_name, avatar, avatar_url, role, status, valid_from, valid_until, group_no, joined_year, member_year, custom_tag, rights, contact, membership_method, membership_application_id, archive, created_at, updated_at FROM gcw_profiles WHERE user_id=#{userId}")
  Map<String,Object> findProfile(@Param("userId") String userId);

  @Select("SELECT CASE WHEN #{authorId} LIKE 'admin:%' THEN (SELECT display_name FROM sys_admin_users WHERE CONCAT('admin:',id)=#{authorId}) ELSE (SELECT display_name FROM gcw_profiles WHERE user_id=#{authorId}) END")
  String findFeedbackAuthorName(@Param("authorId") String authorId);

  @Select("SELECT COUNT(*) FROM gcw_profiles WHERE user_id=#{userId} AND status='active'")
  int countActiveProfile(@Param("userId") String userId);

  @Select("SELECT user_id FROM gcw_profiles WHERE user_id=#{userId} AND status='active' FOR UPDATE")
  @Options(flushCache=Options.FlushCachePolicy.TRUE,useCache=false)
  String lockActiveProfile(@Param("userId") String userId);

  @Select("SELECT COALESCE(MAX(year), YEAR(CURRENT_DATE())) FROM gcw_years WHERE status='active' AND year<=YEAR(CURRENT_DATE())") Integer currentYear();
  @Select("SELECT COALESCE(MAX(year), YEAR(CURRENT_DATE())) FROM gcw_years WHERE status='active'") Integer maxActiveYear();
  @Select("SELECT * FROM gcw_years ORDER BY year DESC")
  List<Map<String,Object>> listYears();
  @Select("SELECT year, annual_theme AS annualTheme, status FROM gcw_years WHERE year=#{year}")
  Map<String,Object> findYear(@Param("year") int year);
  @Select("SELECT * FROM gcw_month_themes WHERE year=#{year} ORDER BY month")
  List<Map<String,Object>> listMonthThemes(@Param("year") int year);
  @Select("SELECT * FROM gcw_month_themes ORDER BY year,month")
  List<Map<String,Object>> listAllMonthThemes();
  @Select("SELECT * FROM gcw_month_themes WHERE year=#{year} AND month=#{month}")
  Map<String,Object> findMonthTheme(@Param("year") int year, @Param("month") int month);

  @Select("SELECT c.id,c.year,c.month,c.title,c.description,c.assignment,c.assignment_html,c.public_access,c.video_url,c.source_type,c.media_asset_id,c.vod_asset_id,c.vod_download_allowed,c.sort_order,c.published,c.published_at,c.created_at,c.updated_at,CASE WHEN c.source_type<>'VOD' THEN 1 WHEN a.state='READY' THEN 1 ELSE 0 END AS video_available,a.unavailable_reason AS video_unavailable_reason FROM gcw_courses c LEFT JOIN gcw_vod_assets a ON a.id=c.vod_asset_id WHERE c.published=1 AND c.deleted_at IS NULL ORDER BY c.sort_order,c.id")
  List<Map<String,Object>> listPublishedCourses();
  @Select("SELECT id, year, month, title, description, assignment, video_url, source_type, media_asset_id, vod_asset_id, vod_download_allowed, sort_order, published FROM gcw_courses WHERE id=#{id} AND deleted_at IS NULL")
  Map<String,Object> findCourse(@Param("id") long id);
  @Select("SELECT id, course_id, title, prompt, active, sort_order FROM gcw_assignment_templates WHERE active=1 AND (course_id IS NULL OR EXISTS(SELECT 1 FROM gcw_courses c WHERE c.id=course_id AND c.deleted_at IS NULL)) ORDER BY sort_order,id")
  List<Map<String,Object>> listActiveTemplates();
  @Select("SELECT id, course_id, title, prompt, active, sort_order FROM gcw_assignment_templates WHERE course_id IS NULL OR EXISTS(SELECT 1 FROM gcw_courses c WHERE c.id=course_id AND c.deleted_at IS NULL) ORDER BY sort_order,id")
  List<Map<String,Object>> listAllTemplates();
  @Select("SELECT id, course_id, title, prompt, active, sort_order FROM gcw_assignment_templates WHERE course_id=#{courseId} AND active=1 ORDER BY sort_order,id")
  List<Map<String,Object>> listTemplatesByCourse(@Param("courseId") long courseId);

  @Select("SELECT `key`, label, category, sort_order, enabled, official, note FROM gcw_tags ORDER BY sort_order,`key`")
  List<Map<String,Object>> listAllTags();
  @Select("SELECT `key`, label, category, sort_order, enabled, official, note FROM gcw_tags WHERE enabled=1 ORDER BY sort_order,`key`")
  List<Map<String,Object>> listEnabledTags();
  @Select("SELECT `key`, label, category, sort_order, enabled, official, note FROM gcw_tags WHERE `key`=#{key}")
  Map<String,Object> findTag(@Param("key") String key);
  @Insert("INSERT INTO gcw_tags(`key`,label,category,sort_order,enabled,official,note) VALUES(#{key},#{label},#{category},#{sortOrder},#{enabled},#{official},#{note}) ON DUPLICATE KEY UPDATE label=VALUES(label),category=VALUES(category),sort_order=VALUES(sort_order),enabled=VALUES(enabled),official=VALUES(official),note=VALUES(note)")
  int upsertTag(Map<String,Object> row);
  @Update("UPDATE gcw_posts SET tag=#{newLabel}, updated_at=NOW(3) WHERE tag=#{oldLabel}")
  int renamePostTag(@Param("oldLabel") String oldLabel, @Param("newLabel") String newLabel);
  @Delete("DELETE FROM gcw_tags WHERE `key`=#{key}")
  int deleteTag(@Param("key") String key);
  @Select("SELECT COUNT(*) FROM gcw_posts WHERE tag=#{label}")
  int countPostsWithTag(@Param("label") String label);

  @Select("SELECT question_text FROM gcw_review_questions WHERE active=1 ORDER BY sort_order,id")
  List<String> listReviewQuestions();
  @Select("SELECT id, question_text, sort_order, active FROM gcw_review_questions ORDER BY sort_order,id")
  List<Map<String,Object>> listReviewQuestionsFull();
  @Insert("INSERT INTO gcw_review_questions(question_text,sort_order,active) VALUES(#{questionText},#{sortOrder},#{active})")
  @Options(useGeneratedKeys=true, keyProperty="id")
  int insertReviewQuestion(Map<String,Object> row);
  @Update("UPDATE gcw_review_questions SET question_text=#{questionText},sort_order=#{sortOrder},active=#{active} WHERE id=#{id}")
  int updateReviewQuestion(Map<String,Object> row);
  @Update("UPDATE gcw_review_questions SET active=0 WHERE id=#{id}")
  int deactivateReviewQuestion(@Param("id") long id);

  @Select("SELECT `key`,value,updated_at FROM gcw_app_config ORDER BY `key`")
  List<Map<String,Object>> listConfig();
  @Select("SELECT `key`,value FROM gcw_app_config WHERE `key`=#{key}")
  Map<String,Object> findConfig(@Param("key") String key);
  @Insert("INSERT INTO gcw_app_config(`key`,value,updated_by) VALUES(#{key},#{value},#{updatedBy}) ON DUPLICATE KEY UPDATE value=VALUES(value),updated_by=VALUES(updated_by),updated_at=NOW(3)")
  int upsertConfig(@Param("key") String key, @Param("value") String value, @Param("updatedBy") String updatedBy);

  @Select("SELECT id, title, body, audience, audience_ref, published, published_at, created_by, created_at, updated_at FROM gcw_announcements ORDER BY created_at DESC")
  List<Map<String,Object>> listAllAnnouncements();
  @Select("SELECT a.id, a.title, a.body, a.published, a.published_at, a.created_at, a.created_by, a.audience, a.audience_ref FROM gcw_announcements a WHERE a.published=1 AND (COALESCE(a.audience,'all')='all' OR (a.audience='group' AND EXISTS(SELECT 1 FROM gcw_profiles p WHERE p.user_id=#{userId} AND p.group_no=a.audience_ref)) OR (a.audience='role' AND EXISTS(SELECT 1 FROM gcw_profiles p WHERE p.user_id=#{userId} AND p.role=a.audience_ref)) OR (a.audience='member' AND a.audience_ref=#{userId})) ORDER BY a.created_at DESC")
  List<Map<String,Object>> listVisibleAnnouncements(@Param("userId") String userId);
  @Select("SELECT id,title,body,audience,audience_ref AS audienceRef,published,published_at AS publishedAt,created_by AS createdBy,created_at AS createdAt,updated_at AS updatedAt FROM gcw_announcements WHERE id=#{id}")
  Map<String,Object> findAnnouncement(@Param("id") long id);
  @Insert("INSERT INTO gcw_announcements(title,body,audience,audience_ref,published,published_at,created_by) VALUES(#{title},#{body},#{audience},#{audienceRef},#{published},#{publishedAt},#{createdBy})")
  @Options(useGeneratedKeys=true, keyProperty="id")
  int insertAnnouncement(Map<String,Object> row);
  @Update("UPDATE gcw_announcements SET title=#{title},body=#{body},audience=#{audience},audience_ref=#{audienceRef},published=#{published},published_at=CASE WHEN #{published}=1 AND published_at IS NULL THEN NOW(3) ELSE published_at END,updated_at=NOW(3) WHERE id=#{id}")
  int updateAnnouncement(Map<String,Object> row);
  @Update("UPDATE gcw_announcements SET published=#{published},published_at=CASE WHEN #{published}=1 AND published_at IS NULL THEN NOW(3) ELSE published_at END,updated_at=NOW(3) WHERE id=#{id}")
  int setAnnouncementPublished(@Param("id") long id, @Param("published") int published);
  @Select("SELECT user_id FROM gcw_profiles WHERE status='active' AND (COALESCE(#{audience},'all')='all' OR (#{audience}='group' AND group_no=#{audienceRef}) OR (#{audience}='role' AND role=#{audienceRef}) OR (#{audience}='member' AND user_id=#{audienceRef}))")
  List<String> listAudienceUserIds(@Param("audience") String audience, @Param("audienceRef") String audienceRef);

  @Select("SELECT id, user_id AS userId, author_name AS authorName, body, visibility, status, week_start AS weekStart, created_at AS createdAt FROM gcw_questions WHERE user_id=#{userId} OR visibility='public' ORDER BY created_at DESC")
  List<Map<String,Object>> listVisibleQuestions(@Param("userId") String userId);
  @Select("SELECT id, user_id AS userId, author_name AS authorName, body, visibility, status, week_start AS weekStart, created_at AS createdAt FROM gcw_questions ORDER BY created_at DESC")
  List<Map<String,Object>> listAllQuestions();
  @Select("SELECT id,user_id AS userId,author_name AS authorName,body,visibility,status,round_id AS roundId,week_start AS weekStart,created_at AS createdAt FROM gcw_questions WHERE id=#{id}")
  Map<String,Object> findQuestion(@Param("id") long id);
  @Insert("INSERT INTO gcw_questions(user_id,author_name,body,visibility,status,week_start) VALUES(#{userId},#{authorName},#{body},#{visibility},'已提交',#{weekStart})")
  @Options(useGeneratedKeys=true, keyProperty="id")
  int insertQuestion(Map<String,Object> row);
  @Update("UPDATE gcw_questions SET status=#{status} WHERE id=#{id}")
  int setQuestionStatus(@Param("id") long id, @Param("status") String status);

  @Select("SELECT a.id, a.question_id AS questionId, a.user_id AS userId, a.author_name AS authorName, a.body, a.is_team AS isTeam, a.created_at AS createdAt FROM gcw_answers a WHERE a.question_id=#{questionId} ORDER BY a.created_at")
  List<Map<String,Object>> listAnswers(@Param("questionId") long questionId);
  @Insert("INSERT INTO gcw_answers(question_id,user_id,author_name,body,is_team) VALUES(#{questionId},#{userId},#{authorName},#{body},#{isTeam})")
  @Options(useGeneratedKeys=true, keyProperty="id")
  int insertAnswer(Map<String,Object> row);

  @Select("SELECT id, user_id, title, body, source, status, author_id, published_at, created_at, updated_at FROM gcw_growth_feedback ORDER BY created_at DESC")
  List<Map<String,Object>> listAllFeedback();
  @Select("SELECT id, user_id AS userId, title, body, source, status, author_id AS authorId, published_at AS publishedAt, created_at AS createdAt, updated_at AS updatedAt FROM gcw_growth_feedback WHERE id=#{id}")
  Map<String,Object> findFeedback(@Param("id") long id);
  @Select("SELECT id, user_id, title, body, source, status, author_id, published_at, created_at, updated_at FROM gcw_growth_feedback WHERE user_id=#{userId} AND status='published' ORDER BY published_at DESC,created_at DESC")
  List<Map<String,Object>> listPublishedFeedback(@Param("userId") String userId);
  @Insert("INSERT INTO gcw_growth_feedback(user_id,title,body,source,status,author_id) VALUES(#{userId},#{title},#{body},#{source},#{status},#{authorId})")
  @Options(useGeneratedKeys=true, keyProperty="id")
  int insertFeedback(Map<String,Object> row);
  @Update("UPDATE gcw_growth_feedback SET user_id=#{userId},title=#{title},body=#{body},source=#{source},status=#{status},author_id=#{authorId},updated_at=NOW(3) WHERE id=#{id}")
  int updateFeedback(Map<String,Object> row);
  @Update("UPDATE gcw_growth_feedback SET status='published',published_at=NOW(3),updated_at=NOW(3) WHERE id=#{id}")
  int publishFeedback(@Param("id") long id);

  @Select("SELECT `key`,name,description,icon,hidden,condition_kind,condition_value,sort_order,enabled FROM gcw_badges WHERE enabled=1 ORDER BY sort_order,`key`")
  List<Map<String,Object>> listEnabledBadges();
  @Select("SELECT `key`,name,description,icon,hidden,condition_kind,condition_value,sort_order,enabled FROM gcw_badges ORDER BY sort_order,`key`")
  List<Map<String,Object>> listAllBadges();
  @Select("SELECT * FROM gcw_badges WHERE `key`=#{key}")
  Map<String,Object> findBadge(@Param("key") String key);
  @Insert("INSERT INTO gcw_badges(`key`,name,description,icon,hidden,condition_kind,condition_value,sort_order,enabled) VALUES(#{key},#{name},#{description},#{icon},#{hidden},#{conditionKind},#{conditionValue},#{sortOrder},#{enabled}) ON DUPLICATE KEY UPDATE name=VALUES(name),description=VALUES(description),icon=VALUES(icon),hidden=VALUES(hidden),condition_kind=VALUES(condition_kind),condition_value=VALUES(condition_value),sort_order=VALUES(sort_order),enabled=VALUES(enabled)")
  int upsertBadge(Map<String,Object> row);

  @Select("SELECT kind,points,daily_cap,enabled,description,updated_at FROM gcw_growth_rules ORDER BY kind")
  List<Map<String,Object>> listRules();
  @Insert("INSERT INTO gcw_growth_rules(kind,points,daily_cap,enabled,description) VALUES(#{kind},#{points},#{dailyCap},#{enabled},#{description}) ON DUPLICATE KEY UPDATE points=VALUES(points),daily_cap=VALUES(daily_cap),enabled=VALUES(enabled),description=VALUES(description)")
  int upsertRule(Map<String,Object> row);

  @Select("SELECT id, actor_id, actor_name, action, target_table, target_id, detail, created_at FROM gcw_audit_logs ORDER BY created_at DESC LIMIT 100")
  List<Map<String,Object>> listRecentAudit();
  @Select("SELECT COUNT(*) FROM gcw_audit_logs")
  int countAudit();
  @Select("SELECT role,perm_key AS permKey,enabled FROM gcw_role_permissions ORDER BY role,perm_key")
  List<Map<String,Object>> listPermissions();
  @Insert("INSERT INTO gcw_role_permissions(role,perm_key,enabled) VALUES(#{role},#{permKey},#{enabled}) ON DUPLICATE KEY UPDATE enabled=VALUES(enabled)")
  int upsertPermission(@Param("role") String role, @Param("permKey") String permKey, @Param("enabled") int enabled);
  @Select("SELECT perm_key FROM gcw_role_permissions WHERE role=#{role} AND enabled=1")
  List<String> listEnabledPermissions(@Param("role") String role);

  @Select("SELECT COUNT(*) FROM gcw_profiles")
  int countMembers();
  @Select("SELECT COUNT(*) FROM gcw_profiles WHERE status='active'")
  int countActiveMembers();
  @Select("SELECT COUNT(*) FROM gcw_member_invites WHERE status='pending'")
  int countPendingInvites();
  @Select("SELECT COUNT(*) FROM gcw_posts WHERE kind='assignment' AND (feedback IS NULL OR feedback='')")
  int countPendingFeedback();
  @Select("SELECT COUNT(*) FROM gcw_courses WHERE published=0 AND deleted_at IS NULL")
  int countDraftCourses();
  @Select("SELECT COUNT(*) FROM gcw_profiles WHERE status='active' AND valid_until IS NOT NULL AND valid_until BETWEEN CURRENT_DATE() AND DATE_ADD(CURRENT_DATE(), INTERVAL 30 DAY)")
  int countExpiringMembers();
  @Select("SELECT COUNT(*) FROM gcw_courses WHERE published=1 AND deleted_at IS NULL")
  int countPublishedCourses();
  @Select("SELECT COUNT(*) FROM gcw_courses WHERE deleted_at IS NULL")
  int countCourses();
  @Select("SELECT COUNT(*) FROM gcw_posts WHERE kind='assignment'")
  int countAssignments();
  @Select("SELECT COUNT(*) FROM gcw_posts")
  int countPosts();
  @Select("SELECT COUNT(*) FROM gcw_posts WHERE hidden=1")
  int countHiddenPosts();
  @Select("SELECT COUNT(*) FROM gcw_posts WHERE featured=1")
  int countFeaturedPosts();
  @Select("SELECT COUNT(*) FROM gcw_questions q WHERE q.withdrawn=0 AND NOT EXISTS(SELECT 1 FROM gcw_qa_materials m WHERE m.question_id=q.id AND m.kind='answer' AND m.state='published') AND (q.round_id IS NOT NULL OR NOT EXISTS(SELECT 1 FROM gcw_answers a WHERE a.question_id=q.id AND a.is_team=1))")
  int countPendingQuestions();
  @Select("SELECT COUNT(*) FROM gcw_questions")
  int countQuestions();
  @Select("SELECT COUNT(*) FROM gcw_learning_progress l JOIN gcw_courses c ON c.id=l.course_id WHERE c.deleted_at IS NULL")
  int countCompletions();
  @Select("SELECT COUNT(*) FROM gcw_weekly_reviews")
  int countReviews();
  @Select("SELECT COALESCE(SUM(points),0) FROM gcw_points_ledger")
  long sumPointsIssued();
  @Select("SELECT COUNT(*) FROM gcw_user_badges")
  int countBadgesAwarded();
  @Select("SELECT COUNT(*) FROM gcw_badge_boxes")
  int countBoxesPending();
  @Select("SELECT COUNT(*) FROM gcw_notifications")
  int countNotifications();
  @Select("SELECT COUNT(*) FROM gcw_announcements WHERE published=1")
  int countAnnouncements();
  @Select("SELECT COUNT(*) FROM gcw_growth_feedback WHERE status='published'")
  int countFeedbackPublished();
  @Select("SELECT COUNT(*) FROM gcw_user_badges WHERE user_id=#{userId} AND badge_key=#{badgeKey}")
  int countUserBadge(@Param("userId") String userId, @Param("badgeKey") String badgeKey);
  @Select("SELECT COUNT(*) FROM gcw_badge_boxes WHERE user_id=#{userId} AND badge_key=#{badgeKey}")
  int countBadgeBox(@Param("userId") String userId, @Param("badgeKey") String badgeKey);

  @Select("SELECT p.id,p.user_id AS userId,p.owner_name AS ownerName,p.tag,p.title,p.body,p.body_html AS bodyHtml,p.image_path AS imagePath,p.visibility,p.kind,p.course_id AS courseId,p.pinned,p.featured,p.hidden,p.feedback,p.feedback_by AS feedbackBy,p.feedback_at AS feedbackAt,p.created_at AS createdAt,p.updated_at AS updatedAt FROM gcw_posts p WHERE p.id=#{id}")
  Map<String,Object> findPost(@Param("id") long id);
  @Select("SELECT "+MEMBER_POST_COLUMNS+" FROM gcw_posts p WHERE p.id=#{id} FOR UPDATE")
  Map<String,Object> lockPost(@Param("id") long id);
  @Select("SELECT p.id,p.user_id AS userId,p.owner_name AS ownerName,p.tag,p.title,p.body,p.body_html AS bodyHtml,p.image_path AS imagePath,p.visibility,p.kind,p.course_id AS courseId,p.pinned,p.featured,p.hidden,p.feedback,p.feedback_by AS feedbackBy,p.feedback_at AS feedbackAt,p.created_at AS createdAt,p.updated_at AS updatedAt FROM gcw_posts p WHERE p.user_id=#{userId} AND p.kind='assignment' AND p.course_id=#{courseId} LIMIT 1")
  Map<String,Object> findAssignment(@Param("userId") String userId, @Param("courseId") long courseId);
  @Insert("INSERT INTO gcw_posts(user_id,owner_name,tag,title,body,image_path,visibility,kind,course_id) VALUES(#{userId},#{ownerName},#{tag},#{title},#{body},#{imagePath},#{visibility},#{kind},#{courseId})")
  @Options(useGeneratedKeys=true, keyProperty="id")
  int insertPost(Map<String,Object> row);
  @Update("UPDATE gcw_posts SET tag=#{tag},title=#{title},body=#{body},visibility=#{visibility},course_id=COALESCE(#{courseId},course_id),image_path=CASE WHEN #{imagePath} IS NULL THEN image_path ELSE #{imagePath} END,updated_at=NOW(3) WHERE id=#{id} AND user_id=#{userId} AND kind<>'official'")
  int updatePost(Map<String,Object> row);
  @Delete("DELETE FROM gcw_posts WHERE id=#{id} AND user_id=#{userId} AND kind<>'official'")
  int deletePostOwned(@Param("id") long id, @Param("userId") String userId);
  @Delete("DELETE FROM gcw_posts WHERE id=#{id}")
  int deletePostAdmin(@Param("id") long id);

  @Select("SELECT COUNT(*) FROM gcw_posts p WHERE id=#{postId} AND hidden=0 AND (visibility='public' OR user_id=#{userId} OR #{staff}=1) AND NOT EXISTS(SELECT 1 FROM gcw_qa_feed f JOIN gcw_questions q ON q.id=f.question_id WHERE f.post_id=p.id AND (q.visibility<>'public' OR q.withdrawn=1 OR EXISTS(SELECT 1 FROM gcw_qa_rounds r WHERE r.id=q.round_id AND (r.enabled=0 OR r.cancelled=1)) OR NOT EXISTS(SELECT 1 FROM gcw_qa_materials m WHERE m.question_id=q.id AND m.kind='answer' AND m.state='published')))")
  int countVisiblePost(@Param("postId") long postId, @Param("userId") String userId, @Param("staff") int staff);
  @Select("SELECT COUNT(*) FROM gcw_posts p WHERE id=#{postId} AND hidden=0 AND (visibility='public' OR user_id=#{userId}) AND NOT EXISTS(SELECT 1 FROM gcw_qa_feed f JOIN gcw_questions q ON q.id=f.question_id WHERE f.post_id=p.id AND (q.visibility<>'public' OR q.withdrawn=1 OR EXISTS(SELECT 1 FROM gcw_qa_rounds r WHERE r.id=q.round_id AND (r.enabled=0 OR r.cancelled=1)) OR NOT EXISTS(SELECT 1 FROM gcw_qa_materials m WHERE m.question_id=q.id AND m.kind='answer' AND m.state='published')))")
  int countVisiblePublicOrOwn(@Param("postId") long postId, @Param("userId") String userId);
  @Select("SELECT user_id FROM gcw_posts WHERE id=#{postId}")
  String findPostOwner(@Param("postId") long postId);

  @Select("SELECT COUNT(*) FROM gcw_post_likes WHERE post_id=#{postId} AND user_id=#{userId}")
  int countLike(@Param("postId") long postId, @Param("userId") String userId);
  @Insert("INSERT INTO gcw_post_likes(post_id,user_id) VALUES(#{postId},#{userId})")
  int insertLike(@Param("postId") long postId, @Param("userId") String userId);
  @Delete("DELETE FROM gcw_post_likes WHERE post_id=#{postId} AND user_id=#{userId}")
  int deleteLike(@Param("postId") long postId, @Param("userId") String userId);
  @Select("SELECT COUNT(*) FROM gcw_post_bookmarks WHERE post_id=#{postId} AND user_id=#{userId}")
  int countBookmark(@Param("postId") long postId, @Param("userId") String userId);
  @Insert("INSERT INTO gcw_post_bookmarks(post_id,user_id) VALUES(#{postId},#{userId})")
  int insertBookmark(@Param("postId") long postId, @Param("userId") String userId);
  @Delete("DELETE FROM gcw_post_bookmarks WHERE post_id=#{postId} AND user_id=#{userId}")
  int deleteBookmark(@Param("postId") long postId, @Param("userId") String userId);
  @Insert("INSERT INTO gcw_post_comments(post_id,user_id,author_name,body,to_name) VALUES(#{postId},#{userId},#{authorName},#{body},#{toName})")
  @Options(useGeneratedKeys=true, keyProperty="id")
  int insertComment(Map<String,Object> row);
  @Select("SELECT id,post_id AS postId,user_id AS userId,author_name AS authorName,body,to_name AS toName,created_at AS createdAt FROM gcw_post_comments WHERE id=#{id}")
  Map<String,Object> findComment(@Param("id") long id);
  @Delete("DELETE FROM gcw_post_comments WHERE id=#{id}")
  int deleteComment(@Param("id") long id);

  @Select("SELECT user_id AS userId, course_id AS courseId, view_count AS viewCount, first_viewed_at AS firstViewedAt, last_viewed_at AS lastViewedAt, last_position AS lastPosition, watched_seconds AS watchedSeconds, completed FROM gcw_course_views WHERE course_id=#{courseId} AND user_id=#{userId}")
  Map<String,Object> findCourseView(@Param("courseId") long courseId, @Param("userId") String userId);
  @Insert("INSERT INTO gcw_course_views(course_id,user_id,view_count,first_viewed_at,last_viewed_at) VALUES(#{courseId},#{userId},1,NOW(3),NOW(3)) ON DUPLICATE KEY UPDATE view_count=view_count+1,last_viewed_at=NOW(3),updated_at=NOW(3)")
  int upsertCourseView(@Param("courseId") long courseId, @Param("userId") String userId);
  @Insert("INSERT INTO gcw_course_view_events(course_id,user_id) VALUES(#{courseId},#{userId})")
  int insertCourseViewEvent(@Param("courseId") long courseId, @Param("userId") String userId);
  @Update("UPDATE gcw_course_views SET last_position=CASE WHEN #{completed}=1 THEN 0 ELSE GREATEST(#{position},0) END, watched_seconds=watched_seconds+GREATEST(#{position}-last_position,0), completed=CASE WHEN completed=1 OR #{completed}=1 THEN 1 ELSE 0 END, updated_at=NOW(3) WHERE course_id=#{courseId} AND user_id=#{userId}")
  int updateCourseProgress(@Param("courseId") long courseId, @Param("userId") String userId, @Param("position") double position, @Param("completed") int completed);
  @Select("SELECT COUNT(*) FROM gcw_learning_progress WHERE user_id=#{userId} AND course_id=#{courseId}")
  int countLearningProgress(@Param("userId") String userId, @Param("courseId") long courseId);
  @Insert("INSERT IGNORE INTO gcw_learning_progress(user_id,course_id) VALUES(#{userId},#{courseId})")
  int insertLearningProgress(@Param("userId") String userId, @Param("courseId") long courseId);
  @Delete("DELETE FROM gcw_learning_progress WHERE user_id=#{userId} AND course_id=#{courseId}")
  int deleteLearningProgress(@Param("userId") String userId, @Param("courseId") long courseId);
  @Select("SELECT l.course_id FROM gcw_learning_progress l JOIN gcw_courses c ON c.id=l.course_id WHERE l.user_id=#{userId} AND c.deleted_at IS NULL")
  List<Long> listDoneCourseIds(@Param("userId") String userId);

  @Select("SELECT user_id AS userId, week_start AS weekStart, answers, draft, visibility, post_id AS postId, created_at AS createdAt, updated_at AS updatedAt FROM gcw_weekly_reviews WHERE user_id=#{userId}")
  List<Map<String,Object>> listReviews(@Param("userId") String userId);
  // Serialize the first submission too, before a weekly review row exists.
  @Select("SELECT user_id FROM gcw_profiles WHERE user_id=#{userId} FOR UPDATE")
  String lockReviewOwner(@Param("userId") String userId);
  @Select("SELECT user_id AS userId, week_start AS weekStart, answers, draft, visibility, post_id AS postId, created_at AS createdAt, updated_at AS updatedAt FROM gcw_weekly_reviews WHERE user_id=#{userId} AND week_start=#{weekStart} FOR UPDATE")
  Map<String,Object> findReview(@Param("userId") String userId, @Param("weekStart") Object weekStart);
  @Insert("INSERT INTO gcw_weekly_reviews(user_id,week_start,answers,draft,visibility,post_id) VALUES(#{userId},#{weekStart},#{answers},#{draft},#{visibility},#{postId}) ON DUPLICATE KEY UPDATE answers=VALUES(answers),draft=VALUES(draft),visibility=VALUES(visibility),post_id=VALUES(post_id),updated_at=NOW(3)")
  int upsertReview(Map<String,Object> row);
  @Update("UPDATE gcw_weekly_reviews SET draft=#{draft},visibility=#{visibility},updated_at=NOW(3) WHERE user_id=#{userId} AND week_start=#{weekStart} AND (draft IS NOT NULL OR answers IS NULL)")
  int updateReviewDraft(@Param("userId") String userId, @Param("weekStart") Object weekStart, @Param("draft") String draft, @Param("visibility") String visibility);

  @Select("SELECT COUNT(*) FROM gcw_questions WHERE user_id=#{userId} AND week_start=#{weekStart}")
  int countUserWeekQuestions(@Param("userId") String userId, @Param("weekStart") Object weekStart);

  @Select("SELECT id, user_id AS userId, kind, ref_id AS refId, points, day, created_at AS createdAt FROM gcw_points_ledger WHERE user_id=#{userId} ORDER BY created_at DESC LIMIT 500")
  List<Map<String,Object>> listLedger(@Param("userId") String userId);
  @Update("UPDATE gcw_profiles SET archive=JSON_SET(COALESCE(archive,JSON_OBJECT()), CONCAT('$.',#{kind}), CAST(#{value} AS JSON)) WHERE user_id=#{userId}")
  int setArchive(@Param("userId") String userId, @Param("kind") String kind, @Param("value") String value);
  @Update("UPDATE gcw_profiles SET archive=JSON_SET(COALESCE(archive,JSON_OBJECT()), '$.letter', #{letter}, '$.vision', #{vision}) WHERE user_id=#{userId}")
  int setLetterArchive(@Param("userId") String userId, @Param("letter") String letter, @Param("vision") String vision);
  @Update("UPDATE gcw_profiles SET archive=JSON_SET(COALESCE(archive,JSON_OBJECT()), '$.goalsByYear', JSON_SET(COALESCE(JSON_EXTRACT(archive,'$.goalsByYear'),JSON_OBJECT()), CONCAT('$.\"',#{year},'\"'), CAST(#{value} AS JSON))) WHERE user_id=#{userId}")
  int setAnnualGoals(@Param("userId") String userId,@Param("year") int year,@Param("value") String value);
  @Select("SELECT user_id AS userId, archive FROM gcw_profiles WHERE user_id=#{userId}")
  Map<String,Object> findArchive(@Param("userId") String userId);
  @Select("SELECT COUNT(*) FROM gcw_points_ledger WHERE user_id=#{userId} AND kind=#{kind} AND day=CURRENT_DATE() AND points>0")
  int countTodayPoints(@Param("userId") String userId, @Param("kind") String kind);
  @Insert("INSERT IGNORE INTO gcw_points_ledger(user_id,kind,ref_id,points,day) VALUES(#{userId},#{kind},#{refId},#{points},CURRENT_DATE())")
  int insertLedger(@Param("userId") String userId, @Param("kind") String kind, @Param("refId") String refId, @Param("points") int points);
  @Insert("INSERT IGNORE INTO gcw_activity_log(user_id,kind,ref_id) VALUES(#{userId},#{kind},#{refId})")
  int insertActivity(@Param("userId") String userId, @Param("kind") String kind, @Param("refId") String refId);
  @Select("SELECT id,user_id AS userId,kind,ref_id AS refId,created_at AS createdAt FROM gcw_activity_log WHERE user_id=#{userId} ORDER BY created_at")
  List<Map<String,Object>> listActivity(@Param("userId") String userId);
  @Insert("INSERT IGNORE INTO gcw_user_badges(user_id,badge_key) VALUES(#{userId},#{badgeKey})")
  int insertUserBadge(@Param("userId") String userId, @Param("badgeKey") String badgeKey);
  @Insert("INSERT IGNORE INTO gcw_badge_boxes(user_id,badge_key) VALUES(#{userId},#{badgeKey})")
  int insertBadgeBox(@Param("userId") String userId, @Param("badgeKey") String badgeKey);
  @Delete("DELETE FROM gcw_badge_boxes WHERE user_id=#{userId} AND badge_key=#{badgeKey}")
  int deleteBadgeBox(@Param("userId") String userId, @Param("badgeKey") String badgeKey);
  @Select("SELECT badge_key FROM gcw_user_badges WHERE user_id=#{userId}")
  List<String> listUserBadges(@Param("userId") String userId);
  @Select("SELECT badge_key FROM gcw_badge_boxes WHERE user_id=#{userId}")
  List<String> listBadgeBoxes(@Param("userId") String userId);
  @Select("SELECT COUNT(*) FROM gcw_points_ledger WHERE user_id=#{userId} AND kind=#{kind}")
  int countLedgerByKind(@Param("userId") String userId, @Param("kind") String kind);
  @Select("SELECT COUNT(DISTINCT p.user_id) FROM gcw_points_ledger l JOIN gcw_posts p ON p.id=l.ref_id WHERE l.user_id=#{userId} AND l.kind='reply' AND p.user_id<>#{userId}")
  int countDistinctRepliedUsers(@Param("userId") String userId);

  @Select("SELECT p.id,p.user_id AS userId,p.owner_name AS ownerName,p.tag,p.title,p.body,p.body_html AS bodyHtml,p.image_path AS imagePath,p.visibility,p.kind,p.course_id AS courseId,p.pinned,p.featured,p.hidden,p.feedback,p.feedback_by AS feedbackBy,p.feedback_at AS feedbackAt,p.created_at AS createdAt,p.updated_at AS updatedAt FROM gcw_posts p WHERE (p.user_id=#{userId} OR (p.visibility='public' AND p.hidden=0)) AND NOT EXISTS(SELECT 1 FROM gcw_qa_feed f JOIN gcw_questions q ON q.id=f.question_id WHERE f.post_id=p.id AND (q.visibility<>'public' OR q.withdrawn=1 OR EXISTS(SELECT 1 FROM gcw_qa_rounds r WHERE r.id=q.round_id AND (r.enabled=0 OR r.cancelled=1)) OR NOT EXISTS(SELECT 1 FROM gcw_qa_materials m WHERE m.question_id=q.id AND m.kind='answer' AND m.state='published'))) ORDER BY p.pinned DESC,p.created_at DESC LIMIT #{size} OFFSET #{offset}")
  List<Map<String,Object>> listMemberPosts(@Param("userId") String userId, @Param("size") int size, @Param("offset") int offset);
  @Select("SELECT COUNT(*) FROM gcw_posts p WHERE (p.user_id=#{userId} OR (p.visibility='public' AND p.hidden=0)) AND NOT EXISTS(SELECT 1 FROM gcw_qa_feed f JOIN gcw_questions q ON q.id=f.question_id WHERE f.post_id=p.id AND (q.visibility<>'public' OR q.withdrawn=1 OR EXISTS(SELECT 1 FROM gcw_qa_rounds r WHERE r.id=q.round_id AND (r.enabled=0 OR r.cancelled=1)) OR NOT EXISTS(SELECT 1 FROM gcw_qa_materials m WHERE m.question_id=q.id AND m.kind='answer' AND m.state='published')))")
  int countVisiblePosts(@Param("userId") String userId);
  String MEMBER_POST_COLUMNS="p.id,p.user_id AS userId,p.owner_name AS ownerName,p.tag,p.title,p.body,p.body_html AS bodyHtml,p.image_path AS imagePath,p.visibility,p.kind,p.course_id AS courseId,p.pinned,p.featured,p.hidden,p.feedback,p.feedback_by AS feedbackBy,p.feedback_at AS feedbackAt,p.created_at AS createdAt,p.updated_at AS updatedAt";
  String MEMBER_POST_VISIBILITY="(p.user_id=#{userId} OR (p.visibility='public' AND p.hidden=0)) AND NOT EXISTS(SELECT 1 FROM gcw_qa_feed f JOIN gcw_questions q ON q.id=f.question_id WHERE f.post_id=p.id AND (q.visibility<>'public' OR q.withdrawn=1 OR EXISTS(SELECT 1 FROM gcw_qa_rounds r WHERE r.id=q.round_id AND (r.enabled=0 OR r.cancelled=1)) OR NOT EXISTS(SELECT 1 FROM gcw_qa_materials m WHERE m.question_id=q.id AND m.kind='answer' AND m.state='published')))";
  @Select("SELECT "+MEMBER_POST_COLUMNS+" FROM gcw_posts p WHERE "+MEMBER_POST_VISIBILITY+" AND LOCATE(#{query},CONCAT(COALESCE(p.title,''),' ',COALESCE(p.body,''),' ',COALESCE(p.tag,''),' ',COALESCE(p.owner_name,''))) > 0 ORDER BY p.created_at DESC,p.id DESC LIMIT #{size}")
  List<Map<String,Object>> searchMemberPosts(@Param("userId") String userId,@Param("query") String query,@Param("size") int size);
  @Select("SELECT "+MEMBER_POST_COLUMNS+" FROM gcw_posts p WHERE p.id=#{id} AND "+MEMBER_POST_VISIBILITY)
  Map<String,Object> findMemberPost(@Param("id") long id,@Param("userId") String userId);
  @Select("SELECT COUNT(*) FROM gcw_post_likes WHERE post_id=#{postId}")
  int countLikesByPost(@Param("postId") long postId);
  @Select("SELECT id,post_id AS postId,user_id AS userId,author_name AS authorName,body,to_name AS toName,created_at AS createdAt FROM gcw_post_comments WHERE post_id=#{postId} ORDER BY created_at")
  List<Map<String,Object>> listCommentsByPost(@Param("postId") long postId);
  @Select("SELECT post_id FROM gcw_post_likes WHERE user_id=#{userId}") List<Long> listLikePostIds(@Param("userId") String userId);
  @Select("SELECT post_id FROM gcw_post_bookmarks WHERE user_id=#{userId}") List<Long> listBookmarkPostIds(@Param("userId") String userId);
  @Select("SELECT p.body FROM gcw_posts p JOIN gcw_weekly_reviews w ON w.post_id=p.id WHERE w.user_id=#{userId} ORDER BY w.week_start DESC LIMIT 1")
  Map<String,Object> latestReview(@Param("userId") String userId);
  @Select("SELECT CONCAT(COUNT(*),':',COALESCE(MAX(updated_at),'-')) FROM gcw_posts")
  String postFingerprint(@Param("userId") String userId);
  @Insert("INSERT INTO gcw_weekly_reviews(user_id,week_start,draft,visibility) VALUES(#{userId},#{weekStart},#{draft},#{visibility}) ON DUPLICATE KEY UPDATE updated_at=IF(draft IS NOT NULL OR answers IS NULL OR JSON_LENGTH(answers)=0,NOW(3),updated_at),draft=IF(draft IS NOT NULL OR answers IS NULL OR JSON_LENGTH(answers)=0,VALUES(draft),draft)")
  int insertReviewDraft(@Param("userId") String userId, @Param("weekStart") Object weekStart, @Param("draft") String draft, @Param("visibility") String visibility);
  @Update("UPDATE gcw_posts SET tag=#{tag},title=#{title},body=#{body},visibility=#{visibility},updated_at=NOW(3) WHERE id=#{id} AND user_id=#{userId} AND kind<>'official'")
  int updateReviewPost(Map<String,Object> row);
  @Update("UPDATE gcw_profiles SET display_name=#{displayName},updated_at=NOW(3) WHERE user_id=#{userId}")
  int updateProfileName(@Param("userId") String userId, @Param("displayName") String displayName);
  @Update("UPDATE gcw_posts SET owner_name=#{displayName} WHERE user_id=#{userId}")
  int syncPostDisplayNames(@Param("userId") String userId, @Param("displayName") String displayName);
  @Update("UPDATE gcw_post_comments SET author_name=#{displayName} WHERE user_id=#{userId}")
  int syncCommentDisplayNames(@Param("userId") String userId, @Param("displayName") String displayName);
  @Update("UPDATE gcw_questions SET author_name=#{displayName} WHERE user_id=#{userId}")
  int syncQuestionDisplayNames(@Param("userId") String userId, @Param("displayName") String displayName);
  @Update("UPDATE gcw_answers SET author_name=#{displayName} WHERE user_id=#{userId}")
  int syncAnswerDisplayNames(@Param("userId") String userId, @Param("displayName") String displayName);
  @Update("UPDATE gcw_member_invites SET display_name=#{displayName} WHERE bound_user_id=#{userId}")
  int syncInviteDisplayNames(@Param("userId") String userId, @Param("displayName") String displayName);
  // Historical logs do not store actor type; preserve ambiguous independent-admin IDs.
  @Update("UPDATE gcw_audit_logs l SET l.actor_name=#{displayName} WHERE l.actor_id=#{userId} AND NOT EXISTS (SELECT 1 FROM sys_admin_users a WHERE CAST(a.id AS CHAR CHARACTER SET utf8mb4) COLLATE utf8mb4_unicode_ci=l.actor_id)")
  int syncAuditDisplayNames(@Param("userId") String userId, @Param("displayName") String displayName);
  @Update("UPDATE gcw_weekly_reviews w JOIN gcw_posts p ON p.id=w.post_id SET p.owner_name=#{displayName} WHERE w.user_id=#{userId}")
  int syncReviewDisplayNames(@Param("userId") String userId, @Param("displayName") String displayName);


  String ADMIN_POST_FILTER=" WHERE (#{kind} IS NULL OR p.kind=#{kind}) AND (COALESCE(#{search},'')='' OR p.title LIKE CONCAT('%',#{search},'%') OR p.body LIKE CONCAT('%',#{search},'%') OR COALESCE(p.owner_name,'') LIKE CONCAT('%',#{search},'%')) AND (COALESCE(#{scope},'')='' OR #{scope}='全部' OR (#{scope}='精选' AND p.featured=1) OR (#{scope}='已隐藏' AND p.hidden=1) OR (#{scope}='待反馈' AND p.kind='assignment' AND (p.feedback IS NULL OR p.feedback='')) OR (#{scope} NOT IN ('精选','已隐藏','待反馈') AND p.tag=#{scope})) AND (#{year} IS NULL OR EXISTS(SELECT 1 FROM gcw_courses c WHERE c.id=p.course_id AND c.year=#{year}))";
  default int countAdminPosts(String kind,String search,String scope,Integer year) { return countScopedAdminPosts(kind,search,scope,year,false); }
  @Select("SELECT COUNT(*) FROM gcw_posts p"+ADMIN_POST_FILTER+" AND (#{publicOnly}=0 OR p.visibility='public')")
  int countScopedAdminPosts(@Param("kind") String kind, @Param("search") String search, @Param("scope") String scope, @Param("year") Integer year,@Param("publicOnly") boolean publicOnly);
  default List<Map<String,Object>> listAdminPosts(String kind,String search,String scope,int size,int offset,Integer year) { return listScopedAdminPosts(kind,search,scope,size,offset,year,false); }
  @Select("SELECT p.id,p.user_id AS userId,p.owner_name AS ownerName,p.tag,p.title,p.body,p.body_html AS bodyHtml,p.image_path AS imagePath,p.visibility,p.kind,p.course_id AS courseId,p.pinned,p.featured,p.hidden,p.feedback,p.feedback_by AS feedbackBy,p.feedback_at AS feedbackAt,p.created_at AS createdAt,p.updated_at AS updatedAt FROM gcw_posts p"+ADMIN_POST_FILTER+" AND (#{publicOnly}=0 OR p.visibility='public') ORDER BY p.pinned DESC,p.created_at DESC,p.id DESC LIMIT #{size} OFFSET #{offset}")
  List<Map<String,Object>> listScopedAdminPosts(@Param("kind") String kind, @Param("search") String search, @Param("scope") String scope, @Param("size") int size, @Param("offset") int offset, @Param("year") Integer year,@Param("publicOnly") boolean publicOnly);
    @Update("UPDATE gcw_posts SET featured=#{featured},pinned=#{pinned},hidden=#{hidden},tag=#{tag},title=#{title},body=#{body},visibility=#{visibility},feedback=#{feedback},feedback_by=#{feedbackBy},feedback_at=#{feedbackAt},updated_at=NOW(3) WHERE id=#{id}")
  int adminUpdatePost(Map<String,Object> row);
  @Update("UPDATE gcw_posts SET feedback=#{feedback},feedback_by=#{feedbackBy},feedback_at=NOW(3),updated_at=NOW(3) WHERE id=#{id}")
  int setPostFeedback(@Param("id") long id, @Param("feedback") String feedback, @Param("feedbackBy") String feedbackBy);
  @Select("SELECT c.id,c.year,c.month,c.title,c.published,c.sort_order, (SELECT COUNT(*) FROM gcw_course_views v WHERE v.course_id=c.id) viewUsers, (SELECT COALESCE(SUM(view_count),0) FROM gcw_course_views v WHERE v.course_id=c.id) viewTimes, (SELECT COUNT(*) FROM gcw_learning_progress l WHERE l.course_id=c.id) completions, (SELECT COUNT(*) FROM gcw_course_views v WHERE v.course_id=c.id AND v.completed=1) videoCompletions, (SELECT COUNT(*) FROM gcw_posts p WHERE p.course_id=c.id AND p.kind='assignment') assignments, (SELECT COUNT(*) FROM gcw_posts p WHERE p.course_id=c.id AND p.kind='assignment' AND p.visibility='public') publicAssignments, (SELECT COUNT(*) FROM gcw_posts p WHERE p.course_id=c.id AND p.kind='assignment' AND p.visibility='private') privateAssignments, (SELECT COUNT(*) FROM gcw_posts p WHERE p.course_id=c.id AND p.kind='assignment' AND p.feedback IS NOT NULL AND p.feedback<>'') commentedAssignments, (SELECT COUNT(*) FROM gcw_posts p WHERE p.course_id=c.id AND p.featured=1) featuredAssignments, (SELECT MAX(last_viewed_at) FROM gcw_course_views v WHERE v.course_id=c.id) lastViewedAt FROM gcw_courses c WHERE c.deleted_at IS NULL ORDER BY c.year,c.month,c.sort_order,c.id")
  List<Map<String,Object>> courseStats();
  @Select("SELECT DATE_FORMAT(DATE_SUB(CURRENT_DATE(), INTERVAL 6 DAY), '%Y-%m-%d') AS day")
  String dailyStart();
  @Select("SELECT d.day, (SELECT COUNT(*) FROM gcw_course_view_events e WHERE DATE(e.created_at)=d.day) AS pv, (SELECT COUNT(DISTINCT e.user_id) FROM gcw_course_view_events e WHERE DATE(e.created_at)=d.day) AS uv FROM (SELECT DATE_SUB(CURRENT_DATE(), INTERVAL n DAY) AS day FROM (SELECT 0 n UNION SELECT 1 UNION SELECT 2 UNION SELECT 3 UNION SELECT 4 UNION SELECT 5 UNION SELECT 6) x) d ORDER BY d.day")
  List<Map<String,Object>> courseDaily();
  @Select("SELECT COALESCE(p.display_name,v.user_id) AS name,c.title, v.view_count AS viewCount, COALESCE(v.watched_seconds,0) AS watchedSeconds, v.completed, v.last_viewed_at AS lastViewedAt FROM gcw_course_views v LEFT JOIN gcw_courses c ON c.id=v.course_id LEFT JOIN gcw_profiles p ON p.user_id=v.user_id ORDER BY v.last_viewed_at DESC LIMIT 20")
  List<Map<String,Object>> recentCourseViews();
  @Select("SELECT c.id,c.year,c.month,c.title,c.published,c.sort_order,(SELECT COUNT(*) FROM gcw_course_views v WHERE v.course_id=c.id AND v.completed=1) videoCompletions,(SELECT COUNT(*) FROM gcw_posts p WHERE p.course_id=c.id AND p.kind='assignment') assignments FROM gcw_courses c WHERE c.deleted_at IS NULL AND c.year=#{year} ORDER BY c.month,c.sort_order,c.id")
  List<Map<String,Object>> courseStatsByYear(@Param("year") int year);
  @Update("UPDATE gcw_courses SET year=#{year},month=#{month},title=#{title},description=#{description},assignment=#{assignment},video_url=#{videoUrl},source_type=#{sourceType},media_asset_id=#{mediaAssetId},vod_asset_id=#{vodAssetId},vod_download_allowed=#{vodDownloadAllowed},sort_order=#{sortOrder},published=#{published},published_at=CASE WHEN #{published}=1 AND published_at IS NULL THEN NOW(3) ELSE published_at END,updated_at=NOW(3) WHERE id=#{id} AND deleted_at IS NULL")
  int updateCourse(Map<String,Object> row);
  @Insert("INSERT INTO gcw_courses(year,month,title,description,assignment,video_url,source_type,media_asset_id,vod_asset_id,vod_download_allowed,sort_order,published,published_at,created_by) VALUES(#{year},#{month},#{title},#{description},#{assignment},#{videoUrl},#{sourceType},#{mediaAssetId},#{vodAssetId},#{vodDownloadAllowed},#{sortOrder},#{published},CASE WHEN #{published}=1 THEN NOW(3) ELSE NULL END,#{createdBy})")
  @Options(useGeneratedKeys=true,keyProperty="id")
  int insertCourse(Map<String,Object> row);
  @Insert("INSERT INTO gcw_badges(`key`,name,description,icon,hidden,condition_kind,condition_value,sort_order,enabled) VALUES(#{key},#{name},#{description},#{icon},#{hidden},#{conditionKind},#{conditionValue},#{sortOrder},#{enabled}) ON DUPLICATE KEY UPDATE name=VALUES(name),description=VALUES(description),icon=VALUES(icon),hidden=VALUES(hidden),condition_kind=VALUES(condition_kind),condition_value=VALUES(condition_value),sort_order=VALUES(sort_order),enabled=VALUES(enabled)")
  int saveBadge(Map<String,Object> row);
  @Update("UPDATE gcw_announcements SET published=#{published},published_at=CASE WHEN #{published}=1 AND published_at IS NULL THEN NOW(3) ELSE published_at END,updated_at=NOW(3) WHERE id=#{id}")
  int setAnnouncementPublished2(@Param("id") long id, @Param("published") int published);

  @Select("SELECT `key`,label,category,sort_order,enabled,official,note FROM gcw_tags WHERE label=#{label} LIMIT 1")
  Map<String,Object> findTagByLabel(@Param("label") String label);

}
