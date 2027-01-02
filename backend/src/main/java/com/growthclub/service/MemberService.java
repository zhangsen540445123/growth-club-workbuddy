package com.growthclub.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.growthclub.auth.WeChatClient;
import com.growthclub.common.*;
import com.growthclub.mapper.*;
import com.growthclub.security.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

@Service
public class MemberService {
  private final MemberMapper mapper;
  private final IdentityMapper identityMapper;
  private final GrowthService growth;
  private final NotificationMapper notificationMapper;
  private final FileMapper fileMapper;
  private final WeChatClient wechatClient;
  private final JsonSupport json;
  @org.springframework.beans.factory.annotation.Autowired private com.growthclub.publiccontent.CourseMaterials courseMaterials;
  @org.springframework.beans.factory.annotation.Autowired private com.growthclub.badges.BadgeThemeService badgeThemes;
  @org.springframework.beans.factory.annotation.Autowired private org.springframework.jdbc.core.JdbcTemplate qaJdbc;

  public MemberService(MemberMapper mapper, IdentityMapper identityMapper, GrowthService growth,
                       NotificationMapper notificationMapper, FileMapper fileMapper,
                       WeChatClient wechatClient, JsonSupport json) {
    this.mapper=mapper; this.identityMapper=identityMapper; this.growth=growth;
    this.notificationMapper=notificationMapper; this.fileMapper=fileMapper;
    this.wechatClient=wechatClient; this.json=json;
  }

  public boolean isStaff() {
    AuthPrincipal p=SecurityUtils.currentOrNull();
    if (p==null) return false;
    return CurrentIdentityResolver.staff(p.role());
  }
  public void requireActiveMember() {
    AuthPrincipal p=SecurityUtils.current();
    boolean transactional=org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive();
    if (!p.isMemberAccount() || (transactional?mapper.lockActiveProfile(p.id())==null:mapper.countActiveProfile(p.id())==0))
      throw ApiException.forbidden("membership_required", ErrorMessages.of("membership_required"));
  }
  public void requireStaff() { if (!isStaff()) throw ApiException.forbidden("forbidden", ErrorMessages.of("forbidden")); }
  public void requireScopedStaff() { requireStaff(); }
  public void requirePermission(String key) {
    AuthPrincipal p=SecurityUtils.current();
    if ("admin".equals(p.role())) return;
    requireStaff();
    if (!mapper.listEnabledPermissions(p.role()).contains(key))
      throw ApiException.forbidden("forbidden","当前身份没有这项操作的权限，请联系管理员。");
  }
  public String currentUserId() { return SecurityUtils.current().id(); }
  public String displayName() { return SecurityUtils.current().isAdminAccount()?SecurityUtils.current().displayName():identityMapper.findDisplayName(currentUserId()); }

  public Map<String,Object> myState() {
    requireActiveMember(); String uid=currentUserId(); int year=currentYear(); int month=LocalDate.now(ZoneId.of("Asia/Shanghai")).getMonthValue();
    Map<String,Object> profile=Maps.camelMap(mapper.findProfile(uid));
    profile.put("phoneVerified",identityMapper.countVerifiedPhoneForUser(uid)>0);
    MembershipLabels.enrich(profile);
    enrichAvatar(profile);
    Map<String,Object> out=new LinkedHashMap<>();
    out.put("profile",profile);
    out.put("identity",identity());
    out.put("meta",Maps.map("role","member","viewMode","member","currentYear",year,"currentMonth",month,"calendarMonth",month,"fingerprint",fingerprint(uid)));
    out.put("config",myConfig(uid,year,month));
    out.put("posts",postProjection(mapper.listMemberPosts(uid,300,0),uid));
    out.put("postsTotal",mapper.countVisiblePosts(uid));
    out.put("done",mapper.listDoneCourseIds(uid));
    out.put("likes",mapper.listLikePostIds(uid));
    out.put("saved",mapper.listBookmarkPostIds(uid));
    // Q&A detail is paginated separately; never ship transcripts/history to every home refresh.
    out.put("questions",List.of());
    out.put("reviews",myReviews(uid));
    out.put("drafts",myDrafts(uid));
    out.put("activity",myActivity(uid));
    out.put("game",myGame(uid));
    out.put("notifications",myNotifications(uid));
    if(badgeThemes!=null)out.putAll(badgeThemes.memberProjection());
    else out.put("badgeCatalog",Maps.camelList(mapper.listEnabledBadges()));
    out.put("rules",myRules());
    out.put("letter",textArchive(profile,"letter"));
    out.put("vision",textArchive(profile,"vision"));
    int goalsYear=com.growthclub.annualgoals.AnnualGoalArchives.currentYear();
    out.put("goals",com.growthclub.annualgoals.AnnualGoalArchives.local(profile.get("archive"),goalsYear,json));
    out.put("goalsYear",goalsYear);
    out.put("review",latestReviewBody(uid));
    out.put("returning",false);
    out.put("read",notificationMapper.unreadCount(uid)==0);
    out.put("enums",enums());
    return out;
  }

  public Map<String,Object> enums() {
    AuthPrincipal p=SecurityUtils.currentOrNull(); String role=p==null?"member":p.role();
    Map<String,Object> out=new LinkedHashMap<>();
    out.put("roles",List.of("admin","operator","assistant","member"));
    out.put("roleLabels",Map.of("admin","管理员","operator","运营","assistant","助教","member","会员"));
    out.put("awardKinds",List.of("course","work","good","restart","reply","review","question","letter","goals","vision"));
    out.put("badgeConditions",List.of("work_count","course_count","good_count","review_count","restart_count","reply_distinct","archive_letter","archive_goals"));
    out.put("badgeConditionLabels",Map.of("work_count","累计提交作业","course_count","累计完成课程","good_count","累计报喜","review_count","累计周复盘","restart_count","累计温柔重启","reply_distinct","回应不同伙伴动态","archive_letter","写给未来的信","archive_goals","填写年度目标"));
    out.put("postKinds",List.of("post","assignment","goodnews","review","official","restart"));
    out.put("visibility",List.of("public","private"));
    out.put("months",java.util.stream.IntStream.rangeClosed(1,12).boxed().toList());
    out.put("years",mapper.listYears().stream().map(x->x.get("year")).toList());
    out.put("yearList",Maps.camelList(mapper.listYears()));
    out.put("currentYear",currentYear()); out.put("currentMonth",LocalDate.now(ZoneId.of("Asia/Shanghai")).getMonthValue());
    out.put("yearStartMonth",1); out.put("yearStartLabel","每年 1 月 1 日");
    out.put("businessYearNote","业务年度按自然年自然月推进，每年 1 月 1 日开启新年度，不从 12 月开始。");
    out.put("statuses",List.of("active","paused","expired"));
    out.put("statusLabels",Map.of("active","有效","paused","暂停","expired","已停用"));
    out.put("questionStatuses",List.of("已提交","待筛选","已入选","暂缓","已回答"));
    out.put("audienceOptions",List.of("all","group","role","member"));
    out.put("audienceLabels",Map.of("all","全体会员","group","按小组","role","按角色","member","指定会员"));
    out.put("metricNotes",Map.of("viewTimes","会员打开课程视频的次数（打开次数，非观看时长）","completedCount","学员手动点击「标记已学」的自报完成人次","videoCompletedCount","视频播放到结尾的真实完播人次","commentedCount","已写入团队点评的作业份数（单一真源：posts.feedback）","watchedSeconds","累计播放进度上报的秒数（最小埋点，不逐秒采集）"));
    List<Map<String,Object>> tags=Maps.camelList(mapper.listAllTags()); out.put("tags",tags);
    out.put("categories",tags.stream().filter(t->Maps.flag(t.get("enabled")) && "广场分类".equals(t.get("category"))).map(t->t.get("label")).toList());
    out.put("postTags",tags.stream().filter(t->Maps.flag(t.get("enabled")) && "动态标签".equals(t.get("category"))).map(t->t.get("label")).toList());
    out.put("officialTag",tags.stream().filter(t->Maps.flag(t.get("enabled")) && Maps.flag(t.get("official"))).map(t->Maps.text(t.get("label"))).findFirst().orElse("强哥思考笔记"));
    out.put("tagRule","成长广场「年度目标」标签：会员从中央加号发布动态时选择该标签，或在成长档案保存年度目标后发布；只有标签为「年度目标」且设为公开的动态会出现在该分类。标签名称与分类由后台「标签管理」配置。");
    out.put("permissions",permissions(role));
    return out;
  }

  private Map<String,Object> permissions(String role) {
    List<Map<String,Object>> rows=mapper.listPermissions(); Set<String> keys=new LinkedHashSet<>();
    for (Map<String,Object> r: rows) keys.add(String.valueOf(r.get("permKey")));
    List<Map<String,Object>> catalog=new ArrayList<>();
    for (String k: keys) catalog.add(Map.of("key",k,"label",permLabel(k)));
    Map<String,Object> matrix=new LinkedHashMap<>();
    for (String r: List.of("admin","operator","assistant","member")) {
      Map<String,Object> row=new LinkedHashMap<>();
      for (String k: keys) row.put(k,"admin".equals(r)||rows.stream().anyMatch(x->r.equals(x.get("role"))&&k.equals(x.get("permKey"))&&Maps.flag(x.get("enabled"))));
      matrix.put(r,row);
    }
    return Map.of("catalog",catalog,"matrix",matrix,"mine",matrix.getOrDefault(role,Map.of()),"roleLabels",Map.of("admin","管理员","operator","运营","assistant","助教","member","会员"));
  }
  private String permLabel(String key) {
    return switch(key) {
      case "manage_members"->"管理会员"; case "manage_invites"->"管理邀请与名册"; case "manage_courses"->"管理课程";
      case "view_course_stats"->"查看课程统计"; case "view_member_list"->"查看会员名册"; case "view_private_posts"->"查看私人作业";
      case "comment_assignment"->"点评学员作业"; case "feature_post"->"设置精选作业"; case "pin_post"->"设置与取消置顶";
      case "moderate_post"->"社区内容审核与编辑"; case "manage_tags"->"管理标签"; case "publish_announcement"->"发布公告";
      case "manage_questions"->"管理答疑"; case "manage_public_content"->"管理公开内容"; case "manage_feedback"->"管理成长反馈"; case "manage_rules"->"管理生长值规则";
      case "manage_review_template"->"管理周复盘模板"; case "manage_roles"->"管理角色权限"; case "export_backup"->"导出与恢复备份";
      case "view_logs"->"查看操作日志"; case "publish_team_post"->"发布团队动态"; case "manage_years"->"管理年度";
        case "rebind_identity"->"换绑会员身份"; case "export_csv"->"导出 CSV"; case "manage_appearance"->"管理外观与皮肤"; default->key;
    };
  }

  public List<String> reviewTemplate() { requireActiveMember(); return mapper.listReviewQuestions(); }
  private Map<String,Object> myConfig(String uid,int year,int month) {
    Map<String,Object> out=new LinkedHashMap<>(); Map<String,Object> y=mapper.findYear(year); Map<String,Object> m=mapper.findMonthTheme(year,month);
    out.put("currentYear",year); out.put("currentMonth",month);
    out.put("annualTheme",y==null?"定好年目标，过好小日子":Maps.text(y.get("annualTheme")));
    out.put("monthTitle",m==null||!Maps.flag(m.get("published"))?"本月学习主题待发布":Maps.text(m.get("title")));
    out.put("monthEyebrow","学习主题"); out.put("monthDescription",m==null?"":Maps.text(m.get("description")));
    List<Map<String,Object>> courses=new ArrayList<>();
    for (Map<String,Object> c: mapper.listPublishedCourses()) { Map<String,Object> x=Maps.camelMap(c); x.put("url","UPLOAD".equals(x.get("sourceType"))?"":x.get("videoUrl")); x.put("hasVideo",com.growthclub.media.CourseMedia.hasVideo(x));x.put("videoAvailable",com.growthclub.media.CourseMedia.hasVideo(x)&&Maps.flag(x.get("videoAvailable"))); if(courseMaterials!=null)courseMaterials.decorate(x);courses.add(x); }
    out.put("courses",courses);
    Map<String,Object> months=new LinkedHashMap<>();
    for (Map<String,Object> t: mapper.listMonthThemes(year)) if (Maps.flag(t.get("published"))) months.put(String.valueOf(t.get("month")),t.get("title"));
    out.put("months",months); out.put("templates",Maps.camelList(mapper.listActiveTemplates()));
    Map<String,Object> byCourse=new LinkedHashMap<>();
    for (Map<String,Object> c: courses) byCourse.put(String.valueOf(c.get("id")),Maps.camelList(mapper.listTemplatesByCourse(Maps.longValue(c.get("id")))));
    out.put("templatesByCourse",byCourse);
    List<Map<String,Object>> notices=Maps.camelList(mapper.listVisibleAnnouncements(uid));
    for(var notice:notices){notice.put("authorName",Maps.keep(mapper.findFeedbackAuthorName(Maps.text(notice.get("createdBy"))),"成长会团队"));notice.put("authorTag",authorTag(notice.get("createdBy")));}
    out.put("notices",notices);
    out.put("categories",enums().get("categories")); out.put("reviewQuestions",mapper.listReviewQuestions());
    List<Map<String,Object>> fb=Maps.camelList(mapper.listPublishedFeedback(uid));
    out.put("feedback",fb.isEmpty()?"":Maps.text(fb.get(0).get("body")));
    List<Map<String,Object>> history=new ArrayList<>();
    for (Map<String,Object> f: fb) { Map<String,Object> h=new LinkedHashMap<>(); h.put("text",f.get("body")); h.put("date",dateOnly(f.get("publishedAt"))); h.put("source",f.get("source")); h.put("title",f.get("title"));h.put("authorName",Maps.keep(mapper.findFeedbackAuthorName(Maps.text(f.get("authorId"))),"成长会团队"));h.put("authorTag",authorTag(f.get("authorId"))); history.add(h); }
    out.put("feedbackHistory",history);
    out.put("coach",scalarConfig(mapper.findConfig("coach"),"服务记录及正式链接待成长会配置。"));
    out.put("group",scalarConfig(mapper.findConfig("group"),"寻找一起行动的伙伴"));
    return out;
  }
  private String dateOnly(Object v) { String s=String.valueOf(Maps.dateValue(v)); return s.length()>=10?s.substring(0,10):s; }
  private String scalarConfig(Map<String,Object> row,String fallback) {
    if (row==null||row.get("value")==null) return fallback;
    try { Object parsed=json.mapper().readValue(String.valueOf(row.get("value")),Object.class); return parsed==null?fallback:String.valueOf(parsed); }
    catch(Exception e){ return String.valueOf(row.get("value")); }
  }
  private Object jsonArchive(Map<String,Object> profile,String key,Object fallback) {
    Object archive=profile.get("archive"); if (archive==null) return fallback;
    try { Map<String,Object> m=json.mapper().readValue(String.valueOf(archive),new TypeReference<>(){}); Object v=m.get(key); return v==null?fallback:v; }
    catch(Exception e){ return fallback; }
  }
  private String textArchive(Map<String,Object> profile,String key) { Object v=jsonArchive(profile,key,""); return v==null?"":String.valueOf(v); }

  public Map<String,Object> postsPage(int page,int size) {
    requireActiveMember(); String uid=currentUserId(); int sz=Math.min(Math.max(size,1),100),pg=Math.max(page,1),off=(pg-1)*sz;
    int total=mapper.countVisiblePosts(uid);
    return Maps.map("page",pg,"size",sz,"total",total,"hasMore",off+sz<total,"items",postProjection(mapper.listMemberPosts(uid,sz,off),uid));
  }
  public List<Map<String,Object>> postProjection(List<Map<String,Object>> rows,String uid) {
    List<Map<String,Object>> out=new ArrayList<>();
    Map<String,Map<String,Object>> authors=new HashMap<>();
    for (Map<String,Object> p: rows) {
      Map<String,Object> x=new LinkedHashMap<>(); long pid=Maps.longValue(p.get("id"));
      x.put("id",pid); x.put("name",uid.equals(p.get("userId"))?"我":Maps.keep(p.get("ownerName"),"会员")); x.put("owner_name",Maps.keep(p.get("ownerName"),"会员")); x.put("tag",p.get("tag")); x.put("title",p.get("title")); x.put("body",p.get("body"));
      if("official".equals(p.get("kind"))&&!Maps.text(p.get("bodyHtml")).isBlank())x.put("bodyNodes",PostRichText.nodes(p.get("bodyHtml")));
      x.put("likes",mapper.countLikesByPost(pid)); List<Map<String,Object>> replies=new ArrayList<>();
      for (Map<String,Object> c: mapper.listCommentsByPost(pid)) { Map<String,Object> r=new LinkedHashMap<>(); r.put("id",c.get("id")); r.put("owner",c.get("userId")); r.put("name",Maps.keep(c.get("authorName"),"伙伴")); r.put("text",c.get("body")); r.put("to",c.get("toName")); replies.add(r); }
      Map<String,Object> author=authors.computeIfAbsent(Maps.text(p.get("userId")),key->{
        Map<String,Object> identity=identityMapper.findAuthorIdentity(key);
        Map<String,Object> profile=identity==null?new LinkedHashMap<>():new LinkedHashMap<>(identity);
        enrichAvatar(profile);return profile;
      });
      x.put("ownerTag",MembershipLabels.displayTag(author)); x.put("feedbackTag",authorTag(p.get("feedbackBy")));
      x.put("ownerAvatar",author.get("avatar")); x.put("ownerAvatarUrl",author.get("avatarUrl"));
      if(qaJdbc!=null){var qa=qaJdbc.queryForList("SELECT question_id FROM gcw_qa_feed WHERE post_id=?",pid);if(!qa.isEmpty())x.put("qaQuestionId",qa.getFirst().get("question_id"));}
      x.put("replies",replies); x.put("featured",Maps.flag(p.get("featured"))); x.put("pinned",Maps.flag(p.get("pinned"))); x.put("private","private".equals(p.get("visibility"))); x.put("hidden",Maps.flag(p.get("hidden")));
      x.put("task",p.get("courseId")); x.put("image_path",p.get("imagePath")); x.put("image",null); x.put("createdAt",Maps.dateValue(p.get("createdAt")));
      x.put("feedback",p.get("feedback")); x.put("feedbackName",Maps.text(p.get("feedback")).isBlank()?null:Maps.keep(mapper.findFeedbackAuthorName(Maps.text(p.get("feedbackBy"))),"成长会团队"));
      x.put("feedbackAt",Maps.dateValue(p.get("feedbackAt"))); x.put("feedbackBy",p.get("feedbackBy")); x.put("kind",p.get("kind")); x.put("owner",p.get("userId")); out.add(x);
    }
    enrichCourseHistory(out);return out;
  }
  public void enrichCourseHistory(List<Map<String,Object>> posts){
    if(qaJdbc==null)return;
    var ids=posts.stream().map(p->p.get("task")).filter(Objects::nonNull).distinct().toList();
    if(ids.isEmpty())return;
    var courses=qaJdbc.queryForList("SELECT id,title FROM gcw_courses WHERE deleted_at IS NOT NULL AND id IN ("+String.join(",",Collections.nCopies(ids.size(),"?"))+")",ids.toArray());
    for(var post:posts)for(var c:courses)if(Maps.text(post.get("task")).equals(Maps.text(c.get("id")))){post.put("courseDeleted",true);post.put("courseTitle",c.get("title"));break;}
  }
  public Map<String,Object> searchPosts(String query,int limit) {
    requireActiveMember();
    String q=query==null?"":query.trim();
    if(q.isEmpty())return Maps.map("items",List.of(),"query",q);
    if(q.length()>200)throw ApiException.badRequest("invalid_input","搜索关键词不能超过 200 字。");
    String uid=currentUserId();
    return Maps.map("items",postProjection(mapper.searchMemberPosts(uid,q,Math.clamp(limit,1,100)),uid),"query",q);
  }
  public Map<String,Object> postById(long id) {
    requireActiveMember();String uid=currentUserId();
    Map<String,Object> post=mapper.findMemberPost(id,uid);
    if(post==null)throw ApiException.notFound("post_not_visible",ErrorMessages.of("post_not_visible"));
    return postProjection(List.of(post),uid).getFirst();
  }
  private List<Map<String,Object>> myQuestions(String uid) {
    List<Map<String,Object>> out=new ArrayList<>();
    for (Map<String,Object> q: mapper.listVisibleQuestions(uid)) {
      Map<String,Object> x=new LinkedHashMap<>(); x.put("id",q.get("id")); x.put("name",uid.equals(q.get("userId"))?"我":Maps.keep(q.get("authorName"),"伙伴")); x.put("body",q.get("body"));
      x.put("authorTag",authorTag(q.get("userId"))); x.put("public","public".equals(q.get("visibility"))); x.put("status",q.get("status")); List<Map<String,Object>> ans=new ArrayList<>();
      for (Map<String,Object> a: mapper.listAnswers(Maps.longValue(q.get("id")))) ans.add(Maps.map("name",Maps.keep(a.get("authorName"),"伙伴"),"authorTag",authorTag(a.get("userId")),"text",a.get("body"),"team",Maps.flag(a.get("isTeam"))));
      x.put("answers",ans); x.put("createdAt",Maps.dateValue(q.get("createdAt"))); out.add(x);
    }
    return out;
  }
  private Map<String,Object> myReviews(String uid) { Map<String,Object> out=new LinkedHashMap<>(); for (Map<String,Object> r: mapper.listReviews(uid)) out.put(String.valueOf(r.get("weekStart")),Maps.map("answers",parseJson(r.get("answers"),new ArrayList<>()),"visibility",r.get("visibility"),"postId",r.get("postId"))); return out; }
  private Map<String,Object> myDrafts(String uid) { Map<String,Object> out=new LinkedHashMap<>(); for (Map<String,Object> r: mapper.listReviews(uid)) if (r.get("draft")!=null) out.put("review:"+r.get("weekStart"),parseJson(r.get("draft"),Collections.emptyMap())); return out; }
  private List<Map<String,Object>> myActivity(String uid) { List<Map<String,Object>> out=new ArrayList<>(); for (Map<String,Object> a: mapper.listActivity(uid)) out.add(Maps.map("kind",a.get("kind"),"id",a.get("refId"),"at",Maps.dateValue(a.get("createdAt")))); return out; }
  private Map<String,Object> myGame(String uid) {
    List<Map<String,Object>> ledger=new ArrayList<>();
    for (Map<String,Object> l: mapper.listLedger(uid)) ledger.add(Maps.map("key",Maps.text(l.get("kind"))+":"+Maps.text(l.get("refId")),"kind",l.get("kind"),"id",l.get("refId"),"points",l.get("points"),"day",String.valueOf(Maps.dateValue(l.get("day")))));
    return Maps.map("ledger",ledger,"badges",mapper.listUserBadges(uid),"boxes",mapper.listBadgeBoxes(uid));
  }
  private List<Map<String,Object>> myNotifications(String uid) {
    List<Map<String,Object>> out=new ArrayList<>();
    for (Map<String,Object> n: notificationMapper.listByUser(uid)) out.add(Maps.map("id",n.get("id"),"title",n.get("title"),"body",n.get("body"),"kind",n.get("kind"),"target_type",n.get("targetType"),"target_id",n.get("targetId"),"read",Maps.flag(n.get("isRead"))||n.get("readAt")!=null,"createdAt",Maps.dateValue(n.get("createdAt"))));
    return out;
  }
  private Map<String,Object> myRules() { Map<String,Object> out=new LinkedHashMap<>(); for (Map<String,Object> r: mapper.listRules()) out.put(String.valueOf(r.get("kind")),Maps.map("points",r.get("points"),"daily_cap",r.get("dailyCap")!=null?r.get("dailyCap"):r.get("daily_cap"),"enabled",Maps.flag(r.get("enabled")))); return out; }
  private String latestReviewBody(String uid) { Map<String,Object> r=mapper.latestReview(uid); return r==null?"":Maps.text(r.get("body")); }
  private int currentYear() { int cy=LocalDate.now(ZoneId.of("Asia/Shanghai")).getYear(); Integer y=mapper.currentYear(); if (y!=null&&y==cy) return y; Integer m=mapper.maxActiveYear(); return m==null?cy:m; }
  private String fingerprint(String uid) { return Maps.text(mapper.postFingerprint(uid))+":"+notificationMapper.unreadCount(uid)+":"+mapper.countVisiblePosts(uid); }
  private Object parseJson(Object raw,Object fallback) { if (raw==null) return fallback; try { return json.mapper().readValue(String.valueOf(raw),Object.class); } catch(Exception e){ return fallback; } }
  private Map<String,Object> ok() { return Maps.map("ok",true); }
  private Map<String,Object> merge(Map<String,Object> a,Map<String,Object> b) { Map<String,Object> o=new LinkedHashMap<>(a); if (b!=null) o.putAll(b); return o; }
  private String truncate(String s,int n) { return s==null?"":(s.length()<=n?s:s.substring(0,n)); }
  private LocalDate parseWeek(String week) { try { return week!=null&&!week.isBlank()?LocalDate.parse(week):LocalDate.now(ZoneId.of("Asia/Shanghai")).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); } catch(Exception e){ throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input")); } }

  @Transactional public Map<String,Object> markCourse(long courseId,boolean completed) {
    requireActiveMember(); String uid=currentUserId(); Map<String,Object> c=mapper.findCourse(courseId);
    if (c==null||(!Maps.flag(c.get("published"))&&!isStaff())) throw ApiException.notFound("course_not_found",ErrorMessages.of("course_not_found"));
    if (completed) { mapper.insertLearningProgress(uid,courseId); return merge(ok(),growth.award(uid,"course",String.valueOf(courseId))); }
    mapper.deleteLearningProgress(uid,courseId); return merge(ok(),Maps.map("points",0,"badges",List.of(),"boxes",List.of()));
  }
  @Transactional public Map<String,Object> upsertPost(Long id,String tag,String title,String body,String visibility,Long courseId,String imagePath,String kind) {
    requireActiveMember(); String uid=currentUserId(); if (body==null||body.trim().isEmpty()) throw ApiException.badRequest("empty_body",ErrorMessages.of("empty_body"));
    String vis=Maps.keep(visibility,"public"), k=Maps.keep(kind,"post");
    if (!List.of("public","private").contains(vis)||!List.of("post","assignment","goodnews","review","restart").contains(k)) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    Map<String,Object> existing=id==null?null:mapper.findPost(id);
    if(id!=null&&qaJdbc!=null&&qaJdbc.queryForObject("SELECT COUNT(*) FROM gcw_qa_feed WHERE post_id=?",Long.class,id)>0)throw ApiException.badRequest("qa_review_required","请在答疑管理中修改关联回答。");
    if ("assignment".equals(k)||(existing!=null&&"assignment".equals(existing.get("kind")))) vis="public";
    if (courseId!=null) { Map<String,Object> c=mapper.findCourse(courseId); if (c==null||(!Maps.flag(c.get("published"))&&!isStaff())) throw ApiException.notFound("course_not_found",ErrorMessages.of("course_not_found")); }
    long postId;
    if (id==null && "assignment".equals(k) && courseId!=null && mapper.findAssignment(uid,courseId)!=null) throw ApiException.badRequest("assignment_already_submitted","这门课的作业已经提交过了，可以直接编辑原作业。");
    if (id!=null) {
      Map<String,Object> row=Maps.map("id",id,"userId",uid,"tag",Maps.keep(tag,"日常分享"),"title",title==null?"":title,"body",body.trim(),"visibility",vis,"courseId",courseId,"imagePath",imagePath);
      if (mapper.updatePost(row)==0) throw ApiException.forbidden("forbidden",ErrorMessages.of("forbidden")); postId=id;
    } else {
      Map<String,Object> row=Maps.map("userId",uid,"ownerName",Maps.keep(displayName(),"会员"),"tag",Maps.keep(tag,"日常分享"),"title",title==null?"":title,"body",body.trim(),"imagePath",imagePath,"visibility",vis,"kind",k,"courseId",courseId);
      mapper.insertPost(row); postId=((Number)row.get("id")).longValue();
    }
    Map<String,Object> r=Maps.map("points",0,"badges",List.of(),"boxes",List.of());
    if ("assignment".equals(k)) r=growth.award(uid,"work",String.valueOf(postId));
    else if ("goodnews".equals(k)) r=growth.award(uid,"good",String.valueOf(postId));
    else if ("restart".equals(k)) r=growth.award(uid,"restart",String.valueOf(postId));
    return merge(Maps.map("ok",true,"id",postId),r);
  }
  @Transactional public Map<String,Object> deletePost(long id) {
    requireActiveMember(); String uid=currentUserId(); Map<String,Object> p=mapper.findPost(id);
    if (p==null) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    if ("official".equals(p.get("kind"))) throw ApiException.forbidden("official_post_readonly",ErrorMessages.of("official_post_readonly"));
    if (mapper.deletePostOwned(id,uid)==0) throw ApiException.forbidden("forbidden",ErrorMessages.of("forbidden")); return ok();
  }
  @Transactional public Map<String,Object> addComment(long postId,String body,String toName) {
    requireActiveMember(); String uid=currentUserId(); if (body==null||body.trim().isEmpty()) throw ApiException.badRequest("empty_body",ErrorMessages.of("empty_body"));
    if (mapper.countVisiblePost(postId,uid,isStaff()?1:0)==0) throw ApiException.notFound("post_not_visible",ErrorMessages.of("post_not_visible"));
    mapper.insertComment(Maps.map("postId",postId,"userId",uid,"authorName",Maps.keep(displayName(),"伙伴"),"body",body.trim(),"toName",toName==null||toName.isBlank()?null:toName.trim()));
    String owner=mapper.findPostOwner(postId); if (owner!=null&&!owner.equals(uid)) {
      notifyInteraction(owner,"有伙伴回应了你",Maps.keep(displayName(),"伙伴")+"："+body.trim(),"comment",postId);
      return merge(ok(),growth.award(uid,"reply",String.valueOf(postId)));
    }
    return merge(ok(),Maps.map("points",0,"badges",List.of(),"boxes",List.of()));
  }
  @Transactional public Map<String,Object> deleteComment(long id) {
    requireActiveMember(); String uid=currentUserId(); Map<String,Object> c=mapper.findComment(id);
    if (c==null) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    String owner=mapper.findPostOwner(Maps.longValue(c.get("postId")));
    if (!uid.equals(c.get("userId"))&&!uid.equals(owner)&&!isStaff()) throw ApiException.forbidden("forbidden",ErrorMessages.of("forbidden"));
    mapper.deleteComment(id); return ok();
  }
  @Transactional public Map<String,Object> toggleLike(long postId) {
    requireActiveMember(); String uid=currentUserId(); if (mapper.countVisiblePost(postId,uid,isStaff()?1:0)==0) throw ApiException.notFound("post_not_visible",ErrorMessages.of("post_not_visible"));
    boolean liked=mapper.countLike(postId,uid)>0; if (liked) mapper.deleteLike(postId,uid); else {
      mapper.insertLike(postId,uid);
      notifyInteraction(mapper.findPostOwner(postId),"收到一个鼓励",Maps.keep(displayName(),"伙伴")+" 给你的动态点了鼓励","like",postId);
    } return Maps.map("ok",true,"liked",!liked);
  }
  @Transactional public Map<String,Object> toggleBookmark(long postId) {
    requireActiveMember(); String uid=currentUserId(); if (mapper.countVisiblePost(postId,uid,isStaff()?1:0)==0) throw ApiException.notFound("post_not_visible",ErrorMessages.of("post_not_visible"));
    boolean saved=mapper.countBookmark(postId,uid)>0; if (saved) mapper.deleteBookmark(postId,uid); else {
      mapper.insertBookmark(postId,uid);
      notifyInteraction(mapper.findPostOwner(postId),"有人收藏了你的分享",Maps.keep(displayName(),"伙伴")+" 收藏了你的动态","bookmark",postId);
    } return Maps.map("ok",true,"saved",!saved);
  }
  private void notifyInteraction(String owner,String title,String body,String kind,long postId) {
    if(owner!=null&&!owner.equals(currentUserId())) notificationMapper.insert(owner,title,body.substring(0,Math.min(body.length(),80)),kind,"post",String.valueOf(postId));
  }
  @Transactional public Map<String,Object> saveReview(String week,List<String> answers,String visibility,boolean draft) {
    requireActiveMember(); String uid=currentUserId(); String vis=Maps.keep(visibility,"private");
    if (!List.of("private","public").contains(vis)) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    LocalDate ws=parseWeek(week);
    mapper.lockReviewOwner(uid);
    if (draft) { Map<String,Object> d=Maps.map("answers",answers==null?List.of():answers,"visibility",vis); mapper.insertReviewDraft(uid,ws,json.write(d),vis); return Maps.map("ok",true,"draft",true); }
    String body=answers==null?"":answers.stream().filter(Objects::nonNull).map(String::trim).filter(a->!a.isEmpty()).collect(java.util.stream.Collectors.joining("\n\n"));
    if (body.isEmpty()) throw ApiException.badRequest("empty_review","先写下一句话吧。");
    long pid; Map<String,Object> existing=mapper.findReview(uid,ws);
    if (existing!=null&&existing.get("postId")!=null) { pid=Maps.longValue(existing.get("postId")); Map<String,Object> post=Maps.map("id",pid,"userId",uid,"tag","周复盘","title",ws+" · 周复盘","body",body,"visibility",vis,"courseId",null,"imagePath",null); mapper.updateReviewPost(post); }
    else { Map<String,Object> post=Maps.map("userId",uid,"ownerName",Maps.keep(displayName(),"会员"),"tag","周复盘","title",ws+" · 周复盘","body",body,"imagePath",null,"visibility",vis,"kind","review","courseId",null); mapper.insertPost(post); pid=((Number)post.get("id")).longValue(); }
    mapper.upsertReview(Maps.map("userId",uid,"weekStart",ws,"answers",json.write(answers==null?List.of():answers),"draft",null,"visibility",vis,"postId",pid));
    return merge(Maps.map("ok",true,"post_id",pid),growth.award(uid,"review",ws.toString()));
  }
  /** Legacy unstructured entry point cannot bypass period and SPAH validation. */
  @Deprecated public Map<String,Object> askQuestion(String body,String visibility) {
    throw ApiException.badRequest("qa_spah_required","请使用当期答疑的 SPAH 表单提交。");
  }
  @Transactional public Map<String,Object> answerQuestion(long qid,String body) {
    return answerQuestion(qid,body,currentUserId(),displayName());
  }
  @Transactional public Map<String,Object> answerQuestion(long qid,String body,String authorId,String authorName) {
    if (body==null||body.trim().isEmpty()) throw ApiException.badRequest("empty_body",ErrorMessages.of("empty_body"));
    if(qaJdbc!=null)qaJdbc.queryForList("SELECT id FROM gcw_qa_control WHERE id=1 FOR UPDATE");
    AuthPrincipal p=SecurityUtils.current(); boolean staff=isStaff(); Map<String,Object> q=mapper.findQuestion(qid);
    if (q==null) throw ApiException.notFound("question_not_found",ErrorMessages.of("question_not_found"));
    if(qaJdbc!=null&&qaJdbc.queryForObject("SELECT COUNT(*) FROM gcw_questions WHERE id=? AND round_id IS NOT NULL",Long.class,qid)>0){
      if(staff)throw ApiException.badRequest("qa_review_required","请在答疑管理中编辑、审核并发布正式回答。");
      if(qaJdbc.queryForObject("SELECT COUNT(*) FROM gcw_questions q JOIN gcw_qa_rounds r ON r.id=q.round_id WHERE q.id=? AND q.withdrawn=0 AND r.enabled=1 AND r.cancelled=0",Long.class,qid)==0)throw ApiException.notFound("question_not_found","问题不可访问。");
    }
    if ("private".equals(q.get("visibility"))&&!staff) throw ApiException.forbidden("forbidden",ErrorMessages.of("forbidden"));
    if(p.isMemberAccount())requireActiveMember();
    if (staff) requirePermission("manage_questions"); else requireActiveMember();
    mapper.insertAnswer(Maps.map("questionId",qid,"userId",authorId,"authorName",Maps.keep(authorName,"伙伴"),"body",body.trim(),"isTeam",staff?1:0));
    if(staff)mapper.setQuestionStatus(qid,"已回答");
    notificationMapper.insert(String.valueOf(q.get("userId")),"你的提问有了回应","点击查看问题回应","answer","qa_question",String.valueOf(qid));
    return Maps.map("ok",true,"notified",true);
  }
  @Transactional public Map<String,Object> saveArchive(String kind,Object value) {
    return saveArchive(kind,value,null);
  }
  @Transactional public Map<String,Object> saveArchive(String kind,Object value,Integer requestedYear) {
    requireActiveMember(); String uid=currentUserId(); if (kind==null||!List.of("letter","vision","goals").contains(kind)) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    if("goals".equals(kind)) {
      int year=com.growthclub.annualgoals.AnnualGoalArchives.currentYear();
      if(requestedYear!=null&&requestedYear!=year)throw new ApiException(409,"goals_year_changed","年度已变化，请确认新年度后重新保存，当前内容尚未保存。");
      if(!(value instanceof List<?> list)||list.size()!=9||list.stream().anyMatch(v->!(v instanceof String)))
        throw ApiException.badRequest("invalid_input","请提交九个格子的文字内容。");
      mapper.setAnnualGoals(uid,year,json.write(value));
    } else mapper.setArchive(uid,kind,json.write(value));
    return merge(ok(),growth.award(uid,kind,"archive"));
  }
  @Transactional public Map<String,Object> saveLetterArchive(String letter,String vision) {
    requireActiveMember(); String uid=currentUserId();
    if(letter==null||vision==null)throw ApiException.badRequest("invalid_input","请同时提交信件文字和图片记录。");
    if(!vision.isEmpty()) {
      Map<String,Object> file=fileMapper.findByPath(vision);
      if(file==null||!uid.equals(file.get("ownerUserId"))||!"image".equals(file.get("kind")))
        throw ApiException.badRequest("invalid_image_path",ErrorMessages.of("invalid_image_path"));
    }
    mapper.setLetterArchive(uid,letter,vision);
    Map<String,Object> result=Maps.map("ok",true,"letter",letter,"vision",vision,"points",0,"fresh",false);
    Set<String> badges=new LinkedHashSet<>(),boxes=new LinkedHashSet<>();
    for(String kind:List.of("letter","vision")) {
      if(("letter".equals(kind)?letter:vision).isBlank())continue;
      Map<String,Object> reward=growth.award(uid,kind,"archive");
      result.put("points",Maps.integer(result.get("points"),0)+Maps.integer(reward.get("points"),0));
      result.put("fresh",Boolean.TRUE.equals(result.get("fresh"))||Boolean.TRUE.equals(reward.get("fresh")));
      if(reward.get("badges") instanceof Collection<?> values)for(Object value:values)badges.add(String.valueOf(value));
      if(reward.get("boxes") instanceof Collection<?> values)for(Object value:values)boxes.add(String.valueOf(value));
    }
    result.put("badges",new ArrayList<>(badges));result.put("boxes",new ArrayList<>(boxes));
    return result;
  }
  @Transactional public Map<String,Object> openBox(String badgeKey) {
    requireActiveMember(); String uid=currentUserId(); Map<String,Object> b=mapper.findBadge(badgeKey);
    if (b==null||!Maps.flag(b.get("hidden"))||!Maps.flag(b.get("enabled"))||mapper.countBadgeBox(uid,badgeKey)==0) throw ApiException.notFound("no_box","没有可开启的盲盒。");
    mapper.deleteBadgeBox(uid,badgeKey); mapper.insertUserBadge(uid,badgeKey);
    return Maps.map("ok",true,"badge_key",badgeKey,"name",b.get("name"),"description",b.get("description"),"icon",b.get("icon"));
  }
  @Transactional public Map<String,Object> updateMyAvatar(String path) {
    requireActiveMember(); String uid=currentUserId(); validateAvatar(uid,path);
    identityMapper.updateAvatar(uid,path);
    Map<String,Object> out=Maps.map("ok",true,"avatar",path);
    String publicUrl=avatarPublicUrl(path); if (publicUrl!=null) out.put("avatarUrl",publicUrl);
    return out;
  }
  private void validateAvatar(String uid,String path) {
    if (path==null||path.isBlank()) throw ApiException.badRequest("invalid_image_path",ErrorMessages.of("invalid_image_path"));
    Map<String,Object> file=fileMapper.findByPath(path);
    if (file==null || !uid.equals(file.get("ownerUserId")) || !"image".equals(file.get("kind")))
      throw ApiException.badRequest("invalid_image_path",ErrorMessages.of("invalid_image_path"));
  }
  @Transactional public Map<String,Object> updateMyPhone(String phoneCode) {
    if(!SecurityUtils.current().isMemberAccount()||mapper.countActiveProfile(currentUserId())==0)throw ApiException.forbidden("membership_required",ErrorMessages.of("membership_required"));
    String phone=PhoneContacts.validate(wechatClient.getPhoneNumber(phoneCode),true);
    String uid=currentUserId();
    PhoneContacts.lock(identityMapper).requireAvailable(phone,uid,null);
    requireActiveMember();
    identityMapper.updateContact(uid,phone);
    qaJdbc.update("DELETE FROM gcw_verified_phone_identities WHERE phone=? OR openid IN (SELECT openid FROM gcw_wechat_identities WHERE user_id=?)",phone,uid);
    qaJdbc.update("INSERT INTO gcw_verified_phone_identities(phone,openid) SELECT ?,openid FROM gcw_wechat_identities WHERE user_id=? ORDER BY id LIMIT 1",phone,uid);
    return Maps.map("ok",true,"contact",phone);
  }
  @Transactional public Map<String,Object> updateMyProfile(String displayName) {
    return updateMyProfile(displayName,null,null);
  }
  @Transactional public Map<String,Object> updateMyProfile(String displayName,String avatarPath,String tag) {
    requireActiveMember(); String nm=displayName==null?"":displayName.trim(); if (nm.isEmpty()||nm.length()>30) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    String uid=currentUserId();
    if(avatarPath!=null)validateAvatar(uid,avatarPath);
    String customTag=null;
    if(tag!=null){requireCanSetTag();customTag=MembershipLabels.customTag(tag);}
    mapper.updateProfileName(uid,nm); int synced=syncDisplayNames(uid,nm);
    Map<String,Object> out=Maps.map("ok",true,"display_name",nm,"synced",synced);
    if(avatarPath!=null){identityMapper.updateAvatar(uid,avatarPath);out.put("avatar",avatarPath);out.put("avatarUrl",avatarPublicUrl(avatarPath));}
    if(tag!=null){identityMapper.updateCustomTag(uid,customTag);out.put("customTag",customTag);out.put("displayTag",MembershipLabels.displayTag(identityMapper.findProfileByUserId(uid)));}
    return out;
  }
  public int syncDisplayNames(String uid,String name) {
    return mapper.syncPostDisplayNames(uid,name)+mapper.syncCommentDisplayNames(uid,name)
      +mapper.syncQuestionDisplayNames(uid,name)+mapper.syncAnswerDisplayNames(uid,name)
      +mapper.syncInviteDisplayNames(uid,name)+mapper.syncAuditDisplayNames(uid,name);
  }
  @Transactional public Map<String,Object> viewCourse(long courseId) {
    requireActiveMember(); Map<String,Object> c=mapper.findCourse(courseId); if (c==null||!Maps.flag(c.get("published"))) throw ApiException.notFound("course_not_found",ErrorMessages.of("course_not_found"));
    String uid=currentUserId(); Map<String,Object> v=mapper.findCourseView(courseId,uid); Object pos=v!=null&&!Maps.flag(v.get("completed"))?v.get("lastPosition"):0;
    mapper.upsertCourseView(courseId,uid); mapper.insertCourseViewEvent(courseId,uid); return Maps.map("ok",true,"position",pos==null?0:pos);
  }
  @Transactional public Map<String,Object> courseProgress(long courseId,double position,boolean completed) {
    if(!Double.isFinite(position)||position<0)throw ApiException.badRequest("invalid_input","播放位置无效。");
    requireActiveMember(); Map<String,Object> c=mapper.findCourse(courseId); if (c==null||!Maps.flag(c.get("published"))) throw ApiException.notFound("course_not_found",ErrorMessages.of("course_not_found"));
    String uid=currentUserId(); if (mapper.findCourseView(courseId,uid)==null) return Maps.map("ok",false,"reason","no_view");
    mapper.updateCourseProgress(courseId,uid,position,completed?1:0); return Maps.map("ok",true,"completed",completed);
  }
  public Map<String,Object> identity() {
    AuthPrincipal p=SecurityUtils.current(); Map<String,Object> out=new LinkedHashMap<>();
    out.put("signedIn",true); out.put("uid",p.id()); out.put("bound",true); out.put("role",p.role()); out.put("roleLabel",roleLabel(p.role())); out.put("name",p.displayName());
    if (p.isMemberAccount()) {
      Map<String,Object> profile=Maps.camelMap(mapper.findProfile(p.id()));
      out.put("contact",profile.get("contact")); out.put("memberNo",profile.get("memberNo")); out.put("status",profile.get("status")); out.put("active","active".equals(profile.get("status")));
      out.put("memberYear",profile.get("memberYear"));out.put("joinedYear",profile.get("joinedYear"));
      out.put("membershipMethod",profile.get("membershipMethod"));out.put("phoneVerified",identityMapper.countVerifiedPhoneForUser(p.id())>0);
      out.put("memberTier",MembershipLabels.tier(profile.get("joinedYear")));out.put("customTag",profile.get("customTag"));
      out.put("displayTag",MembershipLabels.displayTag(profile));out.put("canSetTag",CurrentIdentityResolver.staff(p.role()));
    } else {out.put("displayTag",MembershipLabels.roleLabel(p.role()));out.put("canSetTag",false);}
    out.put("permissions",permissions(p.role()).get("mine")); return out;
  }
  public String authorTag(Object userId){
    return MembershipLabels.displayTag(identityMapper.findAuthorIdentity(Maps.text(userId)));
  }
  @Transactional public Map<String,Object> updateMyTag(String tag){
    requireActiveMember();
    requireCanSetTag();
    String value=MembershipLabels.customTag(tag);
    identityMapper.updateCustomTag(currentUserId(),value);
    return Maps.map("ok",true,"customTag",value,"displayTag",MembershipLabels.displayTag(identityMapper.findProfileByUserId(currentUserId())));
  }
  private void requireCanSetTag(){
    if(!isStaff())throw ApiException.forbidden("tag_auto_for_members","会员等级按加入年份自动计算，团队成员可以设置对外标签。");
  }
  @Transactional public Map<String,Object> markNotificationRead(long id) {
    requireActiveMember();
    String uid=currentUserId(); notificationMapper.markRead(id,uid); return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> markAllNotificationsRead() {
    requireActiveMember();
    String uid=currentUserId(); notificationMapper.markAllRead(uid); return Maps.map("ok",true);
  }

  private String roleLabel(String r) { return switch(r==null?"":r){case "admin"->"管理员";case "operator"->"运营";case "assistant"->"助教";default->"会员";}; }
  private void enrichAvatar(Map<String,Object> profile) {
    if (profile==null) return;
    Object avatar=profile.get("avatar");
    if (avatar==null||String.valueOf(avatar).isBlank()) return;
    String url=avatarPublicUrl(String.valueOf(avatar));
    if (url!=null) profile.put("avatarUrl",url);
  }
  public String avatarPublicUrl(String path) {
    Map<String,Object> file=fileMapper.findByPath(path);
    if (file==null) return null;
    Object key=file.get("accessKey"); if (key==null) key=file.get("access_key");
    return key==null||String.valueOf(key).isBlank()?null:com.growthclub.storage.FileUrls.publicUrl(null,String.valueOf(key));
  }
}
