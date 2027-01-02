package com.growthclub.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.growthclub.common.*;
import com.growthclub.config.AppProperties;
import com.growthclub.media.CourseMedia;
import com.growthclub.mapper.*;
import com.growthclub.security.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class AdminService {
  private final MemberMapper mapper;
  private final IdentityMapper identityMapper;
  private final AdminMapper adminMapper;
  private final MemberService member;
  private final NotificationService notificationService;
  private final AuditService audit;
  private final JsonSupport json;
  private final JdbcTemplate jdbc;
  private final AppProperties props;
  @org.springframework.beans.factory.annotation.Autowired private FileMapper postFiles;
  @org.springframework.beans.factory.annotation.Autowired private com.growthclub.publiccontent.CourseMaterials courseMaterials;
  @org.springframework.beans.factory.annotation.Autowired private CourseMedia courseMedia; @org.springframework.beans.factory.annotation.Autowired private com.growthclub.media.ContentDeletionService deletions;
  @org.springframework.beans.factory.annotation.Autowired private com.growthclub.media.MediaRestoreGuard mediaRestore;
  @org.springframework.beans.factory.annotation.Autowired private com.growthclub.badges.BadgeThemeService badgeThemes;
  @org.springframework.beans.factory.annotation.Autowired private com.growthclub.appearance.AppearanceService appearance;

  public AdminService(MemberMapper mapper, IdentityMapper identityMapper, AdminMapper adminMapper,
                      MemberService member, NotificationService notificationService, AuditService audit,
                      JsonSupport json, JdbcTemplate jdbc, AppProperties props) {
    this.mapper=mapper; this.identityMapper=identityMapper; this.adminMapper=adminMapper; this.member=member;
    this.notificationService=notificationService; this.audit=audit; this.json=json; this.jdbc=jdbc; this.props=props;
  }
  private AuthPrincipal actor() { return SecurityUtils.current(); }
  private String actorName() { return actor().displayName(); }
  private String contentAuthorId() {
    if(!actor().isAdminAccount())return actor().id();
    var account=adminMapper.findById(Long.parseLong(actor().id()));
    String linked=account==null?"":Maps.text(account.get("linkedProfileUserId"));
    return linked.isBlank()?"admin:"+actor().id():linked;
  }
  private int currentYear() {
    int cy=LocalDate.now(ZoneId.of("Asia/Shanghai")).getYear(); Integer y=mapper.currentYear();
    if (y!=null&&y==cy) return y; Integer m=mapper.maxActiveYear(); return m==null?cy:m;
  }

  public Map<String,Object> state() {
    member.requireStaff(); AuthPrincipal p=actor(); String role=p.role();
    boolean assistant="assistant".equals(role);
    Map<String,Object> out=new LinkedHashMap<>();
    out.put("profile",Maps.camelMap(identityMapper.findProfileByUserId(p.id())));
    List<Map<String,Object>> members=hasPerm("view_member_list")||hasPerm("manage_members")?Maps.camelList(identityMapper.listProfiles()):List.of();
    members.forEach(MembershipLabels::enrich);
    out.put("role",role); out.put("members",members);
    out.put("membershipApplicationCount",hasPerm("manage_members")?jdbc.queryForObject("SELECT COUNT(*) FROM gcw_membership_applications WHERE status='PENDING'",Integer.class):0);
    out.put("invites",hasPerm("manage_invites")?Maps.camelList(identityMapper.listInvites(null)):List.of());
    out.put("groups",Maps.camelList(identityMapper.listGroups()));
    out.put("courses",courses(assistant));
    out.put("templates",Maps.camelList(mapper.listAllTemplates()));
    out.put("monthThemes",Maps.camelList(mapper.listAllMonthThemes()));
    out.put("posts",adminPostProjection(200,assistant));
    out.put("postsTotal",assistant?mapper.countAssignments():mapper.countPosts());
    out.put("questions",List.of());
    out.put("notices",hasPerm("publish_announcement")?Maps.camelList(mapper.listAllAnnouncements()):List.of());
    out.put("reviewQuestions",Maps.camelList(mapper.listReviewQuestionsFull()));
    out.put("feedback",hasPerm("manage_feedback")?Maps.camelList(mapper.listAllFeedback()):List.of());
    out.put("rules",hasPerm("manage_rules")?Maps.camelList(mapper.listRules()):List.of());
    out.put("badges",hasPerm("manage_rules")?Maps.camelList(mapper.listAllBadges()):List.of());
    out.put("ledger",List.of()); out.put("config",configMap());
    out.put("stats",stats());
    out.put("logs",hasPerm("view_logs")?Maps.camelList(mapper.listRecentAudit()):List.of());
    out.put("enums",member.enums());
    out.put("fingerprint",fingerprint());
    out.put("meta",Maps.map("role",role,"scope",assistant?"assistant":"full","currentYear",currentYear(),"currentMonth",LocalDate.now(ZoneId.of("Asia/Shanghai")).getMonthValue()));
    return out;
  }

  private List<Map<String,Object>> courses(boolean assistant) {
    List<Map<String,Object>> out=new ArrayList<>();
    for (Map<String,Object> c: assistant?mapper.listPublishedCourses():allCourses()) { Map<String,Object> x=Maps.camelMap(c); x.put("url","UPLOAD".equals(x.get("sourceType"))?"":x.get("videoUrl")); x.put("hasVideo",CourseMedia.hasVideo(x));x.put("videoAvailable",CourseMedia.hasVideo(x)&&Maps.flag(x.get("videoAvailable"))); x.put("sort_order",x.get("sortOrder")); if(courseMaterials!=null)courseMaterials.decorate(x);out.add(x); }
    return out;
  }
  private List<Map<String,Object>> allCourses() { return jdbc.queryForList("SELECT c.id,c.year,c.month,c.title,c.description,c.assignment,c.assignment_html,c.public_access,c.video_url,c.source_type,c.media_asset_id,c.vod_asset_id,c.vod_download_allowed,c.sort_order,c.published,c.published_at,c.created_by,c.created_at,c.updated_at,CASE WHEN c.source_type<>'VOD' THEN 1 WHEN a.state='READY' THEN 1 ELSE 0 END AS video_available,a.unavailable_reason AS video_unavailable_reason FROM gcw_courses c LEFT JOIN gcw_vod_assets a ON a.id=c.vod_asset_id WHERE c.deleted_at IS NULL ORDER BY c.year,c.month,c.sort_order,c.id"); }
  private List<Map<String,Object>> allQuestions() {
    List<Map<String,Object>> out=new ArrayList<>();
    for (Map<String,Object> q: mapper.listAllQuestions()) out.add(Maps.map("id",q.get("id"),"name",Maps.keep(q.get("authorName"),"会员"),"body",q.get("body"),"public","public".equals(q.get("visibility")),"status",q.get("status"),"answers",answers(Maps.longValue(q.get("id"))),"createdAt",Maps.dateValue(q.get("createdAt"))));
    return out;
  }
  private List<Map<String,Object>> answers(long qid) { List<Map<String,Object>> out=new ArrayList<>(); for (Map<String,Object> a: mapper.listAnswers(qid)) out.add(Maps.map("name",Maps.keep(a.get("authorName"),"伙伴"),"text",a.get("body"),"team",Maps.flag(a.get("isTeam")))); return out; }
  private Map<String,Object> configMap() {
    Map<String,Object> out=new LinkedHashMap<>();
    for (Map<String,Object> c: mapper.listConfig()) if(!com.growthclub.badges.BadgeThemeService.CONFIG_KEY.equals(c.get("key"))&&!com.growthclub.appearance.AppearanceService.CONFIG_KEY.equals(c.get("key"))) out.put(String.valueOf(c.get("key")),parseJson(c.get("value"),c.get("value")));
    return out;
  }
  public Map<String,Object> stats() {
    member.requireStaff();
    return Maps.map("members",mapper.countMembers(),"activeMembers",mapper.countActiveMembers(),"pendingInvites",mapper.countPendingInvites(),
      "pendingFeedback",mapper.countPendingFeedback(),"draftCourses",mapper.countDraftCourses(),"expiringMembers",0,
      "publishedCourses",mapper.countPublishedCourses(),"courses",mapper.countCourses(),"assignments",mapper.countAssignments(),
      "posts",mapper.countPosts(),"hiddenPosts",mapper.countHiddenPosts(),"featuredPosts",mapper.countFeaturedPosts(),
      "pendingQuestions",mapper.countPendingQuestions(),"questions",mapper.countQuestions(),"completions",mapper.countCompletions(),
      "reviews",mapper.countReviews(),"pointsIssued",mapper.sumPointsIssued(),"badgesAwarded",mapper.countBadgesAwarded(),
      "boxesPending",mapper.countBoxesPending(),"notifications",mapper.countNotifications(),"announcements",mapper.countAnnouncements(),
      "feedbackPublished",mapper.countFeedbackPublished(),"auditLogs",mapper.countAudit());
  }
  private String fingerprint() { return String.valueOf(stats().hashCode()); }
  private List<Map<String,Object>> answersFor(long qid) { return answers(qid); }

  public Map<String,Object> postsPage(int page,int size,String kind,String search,String scope,Integer year) {
    member.requireScopedStaff();
    int sz=Math.min(Math.max(size,1),200),pg=Math.max(page,1),off=(pg-1)*sz;
    String k="assistant".equals(actor().role())?"assignment":(kind==null||kind.isBlank()?null:kind);
    boolean publicOnly=!hasPerm("view_private_posts");
    int total=mapper.countScopedAdminPosts(k,search,scope,year,publicOnly);
    List<Map<String,Object>> items=adminPostProjectionRows(mapper.listScopedAdminPosts(k,search,scope,sz,off,year,publicOnly),200);
    return Maps.map("page",pg,"size",sz,"total",total,"pages",(int)Math.ceil(total/(double)sz),"items",items);
  }

  public List<Map<String,Object>> adminPostProjection(int limit,boolean assistantOnly) {
    List<Map<String,Object>> rows=mapper.listScopedAdminPosts(assistantOnly?"assignment":null,null,null,Math.min(Math.max(limit,1),1000),0,null,!hasPerm("view_private_posts"));
    return adminPostProjectionRows(rows,limit);
  }
  private List<Map<String,Object>> adminPostProjectionRows(List<Map<String,Object>> rows,int limit) {
    List<Map<String,Object>> out=new ArrayList<>();
    for (Map<String,Object> p: rows) {
      long pid=Maps.longValue(p.get("id")); Map<String,Object> x=new LinkedHashMap<>();
      x.put("id",pid); x.put("name",Maps.keep(p.get("ownerName"),"会员")); x.put("user_id",p.get("userId")); x.put("tag",p.get("tag"));
      x.put("title",p.get("title")); x.put("body",p.get("body")); x.put("bodyHtml",p.get("bodyHtml")); x.put("private","private".equals(p.get("visibility"))); x.put("visibility",p.get("visibility"));
      x.put("kind",p.get("kind")); x.put("featured",Maps.flag(p.get("featured"))); x.put("pinned",Maps.flag(p.get("pinned"))); x.put("hidden",Maps.flag(p.get("hidden")));
      x.put("task",p.get("courseId")); x.put("image_path",p.get("imagePath")); x.put("feedback",p.get("feedback"));
      x.put("feedbackName",Maps.text(p.get("feedback")).isBlank()?null:Maps.keep(displayNameByUserId(Maps.text(p.get("feedbackBy"))),"成长会团队"));
      x.put("feedbackAt",Maps.dateValue(p.get("feedbackAt"))); x.put("feedbackBy",p.get("feedbackBy")); x.put("likes",mapper.countLikesByPost(pid));
      List<Map<String,Object>> replies=new ArrayList<>();
      for (Map<String,Object> c: mapper.listCommentsByPost(pid)) replies.add(Maps.map("id",c.get("id"),"name",Maps.keep(c.get("authorName"),"伙伴"),"text",c.get("body")));
      x.put("replies",replies); x.put("createdAt",Maps.dateValue(p.get("createdAt"))); out.add(x);
    }
    member.enrichCourseHistory(out);
    return out;
  }
  private String displayNameByUserId(String uid) {
    if(uid==null)return null;
    if(uid.startsWith("admin:")) { var account=adminMapper.findById(Long.parseLong(uid.substring(6)));return account==null?null:Maps.text(account.get("displayName")); }
    return identityMapper.findDisplayName(uid);
  }
  private Object parseJson(Object raw,Object fallback) { if (raw==null) return fallback; try { return json.mapper().readValue(String.valueOf(raw),Object.class); } catch(Exception e){ return fallback; } }

  @Transactional public Map<String,Object> saveCourse(Map<String,Object> p) {
    member.requirePermission("manage_courses"); String title=trim(p.get("title"));
    courseMedia.lockChanges();
    if (title.isEmpty()) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    String url=trim(p.get("url")!=null?p.get("url"):p.get("video_url")!=null?p.get("video_url"):p.get("videoUrl"));
    String source=Maps.keep(p.get("sourceType"),"EXTERNAL"),asset=trim(p.get("mediaAssetId"));
    Integer id=Maps.nullableInt(p.get("id")); int year=Maps.integer(p.get("year"),currentYear()), month=Maps.integer(p.get("month"),1);
    boolean published=Maps.flag(p.get("published"));
    String assignmentHtml=p.containsKey("assignmentHtml")?CourseRichText.clean(p.get("assignmentHtml")):null;
    if(assignmentHtml!=null&&!assignmentHtml.isBlank())p=new LinkedHashMap<>(p);
    if(assignmentHtml!=null&&!assignmentHtml.isBlank())p.put("assignment",CourseRichText.plain(assignmentHtml));
    String vodAsset=trim(p.get("vodAssetId"));
    if((!p.containsKey("sourceType")||"EXTERNAL".equals(source))&&url.isBlank()&&asset.isBlank()&&vodAsset.isBlank())source="NONE";
    courseMedia.validate(source,url,asset,vodAsset,published);
    if(!"EXTERNAL".equals(source))url="";
    if(!"UPLOAD".equals(source))asset="";
    if(!"VOD".equals(source))vodAsset="";
    Map<String,Object> row=Maps.map("id",id,"year",year,"month",month,"title",title,"description",trim(p.get("description")),"assignment",trim(p.get("assignment")),
      "videoUrl",url,"sourceType",source,"mediaAssetId",asset.isBlank()?null:asset,"vodAssetId",vodAsset.isBlank()?null:vodAsset,"vodDownloadAllowed",Maps.boolInt("VOD".equals(source)&&Maps.flag(p.get("vodDownloadAllowed"))),"sortOrder",Maps.integer(p.get("sort_order")!=null?p.get("sort_order"):p.get("sortOrder"),0),"published",Maps.boolInt(published),"createdBy",actor().id());
    long saved;
    if (id!=null) { if (mapper.updateCourse(row)==0) throw ApiException.notFound("not_found",ErrorMessages.of("not_found")); saved=id; }
    else { mapper.insertCourse(row); saved=((Number)row.get("id")).longValue(); }
    jdbc.update("UPDATE gcw_courses SET public_access=COALESCE(?,public_access),assignment_html=COALESCE(?,assignment_html) WHERE id=?",p.containsKey("publicAccess")?Maps.boolInt(Maps.flag(p.get("publicAccess"))):null,assignmentHtml,saved);
    if(p.containsKey("attachments"))courseMaterials.save(saved,p.get("attachments"));
    audit.log(actor().id(),actorName(),"save_course","gcw_courses",String.valueOf(saved),row);
    return Maps.map("ok",true,"id",saved);
  }
  @Transactional public Map<String,Object> publishCourse(long id,boolean published) {
    member.requirePermission("manage_courses");
    courseMedia.lockChanges();
    var course=mapper.findCourse(id);if(course==null)throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    if(published) {var c=Maps.camelMap(course);courseMedia.validate(Maps.keep(c.get("sourceType"),"EXTERNAL"),Maps.text(c.get("videoUrl")),Maps.text(c.get("mediaAssetId")),Maps.text(c.get("vodAssetId")),true);}
    int n=jdbc.update("UPDATE gcw_courses SET published=?,published_at=CASE WHEN ?=1 AND published_at IS NULL THEN NOW(3) ELSE published_at END,updated_at=NOW(3) WHERE id=?",published?1:0,published?1:0,id);
    if (n==0) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    audit.log(actor().id(),actorName(),"publish_course","gcw_courses",String.valueOf(id),Maps.map("published",published));
    return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> saveMonth(int year,int month,String title,boolean published) {
    member.requirePermission("manage_courses");
    jdbc.update("INSERT INTO gcw_month_themes(year,month,title,published) VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE title=VALUES(title),published=VALUES(published),updated_at=NOW(3)",year,month,title==null?"":title.trim(),published?1:0);
    audit.log(actor().id(),actorName(),"save_month","gcw_month_themes",year+"-"+month,Maps.map("title",title,"published",published));
    return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> saveConfig(String key,Object value) {
    member.requirePermission("manage_years");
    if(com.growthclub.badges.BadgeThemeService.CONFIG_KEY.equals(key))throw ApiException.forbidden("forbidden","请通过徽章主题页面切换主题。");
    if(com.growthclub.appearance.AppearanceService.CONFIG_KEY.equals(key))throw ApiException.forbidden("forbidden","请通过外观与皮肤页面切换主题。");
    mapper.upsertConfig(key,json.write(value),actor().id());
    audit.log(actor().id(),actorName(),"set_config","gcw_app_config",key,Maps.map("value",value));
    return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> saveTemplate(Map<String,Object> p) {
    member.requirePermission("manage_courses"); Integer id=Maps.nullableInt(p.get("id"));
    long cid=Maps.longValue(p.get("course_id")!=null?p.get("course_id"):p.get("courseId"))==null?0:Maps.longValue(p.get("course_id")!=null?p.get("course_id"):p.get("courseId"));
    String title=trim(p.get("title")); if (title.isEmpty()) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    int active=Maps.flag(p.get("active"))?1:0, sort=Maps.integer(p.get("sort_order")!=null?p.get("sort_order"):p.get("sortOrder"),0);
    long saved;
    if (id!=null) { int n=jdbc.update("UPDATE gcw_assignment_templates SET course_id=?,title=?,prompt=?,active=?,sort_order=? WHERE id=?",cid,title,trim(p.get("prompt")),active,sort,id); if (n==0) throw ApiException.notFound("not_found",ErrorMessages.of("not_found")); saved=id; }
    else { var k=new org.springframework.jdbc.support.GeneratedKeyHolder(); jdbc.update(con->{var ps=con.prepareStatement("INSERT INTO gcw_assignment_templates(course_id,title,prompt,active,sort_order) VALUES(?,?,?,?,?)",java.sql.Statement.RETURN_GENERATED_KEYS);ps.setLong(1,cid);ps.setString(2,title);ps.setString(3,trim(p.get("prompt")));ps.setInt(4,active);ps.setInt(5,sort);return ps;},k); saved=Objects.requireNonNull(k.getKey()).longValue(); }
    audit.log(actor().id(),actorName(),"save_template","gcw_assignment_templates",String.valueOf(saved),p); return Maps.map("ok",true,"id",saved);
  }
  @Transactional public Map<String,Object> saveReviewQuestion(Map<String,Object> p) {
    member.requirePermission("manage_review_template"); String text=trim(p.get("question_text")!=null?p.get("question_text"):p.get("questionText"));
    if (text.isEmpty()) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    Integer id=Maps.nullableInt(p.get("id")); int sort=Maps.integer(p.get("sort_order")!=null?p.get("sort_order"):p.get("sortOrder"),0); boolean active=!p.containsKey("active")||Maps.flag(p.get("active"));
    Map<String,Object> r=Maps.map("id",id,"questionText",text,"sortOrder",sort,"active",active?1:0);
    long saved; if (id!=null) { mapper.updateReviewQuestion(r); saved=id; } else { mapper.insertReviewQuestion(r); saved=((Number)r.get("id")).longValue(); }
    audit.log(actor().id(),actorName(),"save_review_question","gcw_review_questions",String.valueOf(saved),r); return Maps.map("ok",true,"id",saved);
  }
  @Transactional public Map<String,Object> deleteReviewQuestion(long id) {
    member.requirePermission("manage_review_template"); mapper.deactivateReviewQuestion(id);
    audit.log(actor().id(),actorName(),"deactivate_review_question","gcw_review_questions",String.valueOf(id),null); return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> saveTag(Map<String,Object> p) {
    member.requirePermission("manage_tags"); String key=trim(p.get("key")), label=trim(p.get("label"));
    if (key.isEmpty()) key=label; if (key.isEmpty()||label.isEmpty()) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    Map<String,Object> old=mapper.findTag(key); String oldLabel=old==null?null:Maps.text(old.get("label")); boolean official="官方标签".equals(trim(p.get("category")));
    Map<String,Object> r=Maps.map("key",key,"label",label,"category",trim(p.get("category")).isEmpty()?"广场分类":trim(p.get("category")),"sortOrder",Maps.integer(p.get("sort_order")!=null?p.get("sort_order"):p.get("sortOrder"),50),"enabled",(!p.containsKey("enabled")||Maps.flag(p.get("enabled")))?1:0,"official",official?1:0,"note",trim(p.get("note")));
    mapper.upsertTag(r); int renamed=0; if (oldLabel!=null&&!oldLabel.equals(label)) renamed=mapper.renamePostTag(oldLabel,label);
    audit.log(actor().id(),actorName(),"save_tag","gcw_tags",key,Maps.map("renamedPosts",renamed)); return Maps.map("ok",true,"key",key,"renamedPosts",renamed);
  }
  @Transactional public Map<String,Object> deleteTag(String key) {
    member.requirePermission("manage_tags"); if ("all".equals(key)) throw ApiException.badRequest("protected_tag",ErrorMessages.of("protected_tag"));
    Map<String,Object> t=mapper.findTag(key); if (t==null) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    int affected=mapper.countPostsWithTag(Maps.text(t.get("label"))); mapper.deleteTag(key);
    audit.log(actor().id(),actorName(),"delete_tag","gcw_tags",key,Maps.map("affectedPosts",affected)); return Maps.map("ok",true,"affectedPosts",affected,"label",t.get("label"));
  }
  @Transactional public Map<String,Object> createInvite(Map<String,Object> p) {
    member.requirePermission("manage_invites"); String role=trim(p.get("role")); if (role.isEmpty()) role="member";
    if (!List.of("admin","operator","assistant","member").contains(role)) throw ApiException.badRequest("invalid_role",ErrorMessages.of("invalid_role"));
    String contact=PhoneContacts.validate(p.get("contact"),false);
    PhoneContacts.lock(identityMapper).requireAvailable(contact,null,null);
    int year=MembershipLabels.year(p.containsKey("member_year")?p.get("member_year"):p.get("memberYear"),MembershipLabels.calendarYear());
    String name=Maps.keep(p.get("display_name"),"测试会员").trim();
    Map<String,Object> invite=createInviteInternal(name,role,year,Maps.nullableInt(p.get("group_no")),p.get("rights")==null?null:trim(p.get("rights")),contact.isEmpty()?null:contact);
    audit.log(actor().id(),actorName(),"create_invite","gcw_member_invites",String.valueOf(invite.get("id")),Maps.map("code",invite.get("code"),"member_no",invite.get("member_no"),"role",role,"contact",contact,"member_year",year));
    invite.putAll(Maps.map("ok",true,"role",role,"contact",contact,"member_year",year));return invite;
  }
  @Transactional public Map<String,Object> updateInvite(long id,Map<String,Object> p) {
    member.requirePermission("manage_invites");
    if(p==null||p.isEmpty()||p.keySet().stream().anyMatch(k->!List.of("display_name","contact").contains(k)))
      throw ApiException.badRequest("invalid_input","仅支持修改待认领用户的姓名和手机号。");
    var registry=PhoneContacts.lock(identityMapper);
    var invite=identityMapper.lockInviteById(id);
    if(invite==null)throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    if(!"pending".equals(invite.get("status"))||invite.get("boundUserId")!=null||invite.get("boundAt")!=null)
      throw ApiException.badRequest("invite_not_pending","该用户已认领或名单状态已变化，请刷新后在会员名册中处理。");
    String name=p.containsKey("display_name")?trim(p.get("display_name")):Maps.text(invite.get("displayName"));
    if(name.isEmpty()||name.length()>64)throw ApiException.badRequest("invalid_input","姓名不能为空，且不能超过 64 个字符。");
    String contact=PhoneContacts.validate(p.containsKey("contact")?p.get("contact"):invite.get("contact"),true);
    registry.requireAvailable(contact,null,id);
    if(identityMapper.updatePendingInvite(id,name,contact)!=1)
      throw ApiException.badRequest("invite_not_pending","名单状态已变化，请刷新后重试。");
    audit.log(actor().id(),actorName(),"update_invite","gcw_member_invites",String.valueOf(id),
      Maps.map("before",Maps.map("display_name",invite.get("displayName"),"contact",invite.get("contact")),"after",Maps.map("display_name",name,"contact",contact)));
    return Maps.map("ok",true,"id",id,"display_name",name,"contact",contact);
  }
  @Transactional public Map<String,Object> deleteInvite(long id,boolean force) {
    member.requirePermission("manage_invites"); Map<String,Object> inv=identityMapper.findInviteById(id); if (inv==null) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    if (!force && "bound".equals(inv.get("status"))) throw ApiException.badRequest("bound_requires_force",ErrorMessages.of("bound_requires_force"));
    boolean deactivated=false; if (force&&"bound".equals(inv.get("status"))&&inv.get("boundUserId")!=null) { deactivated=jdbc.update("UPDATE gcw_profiles SET status='expired',updated_at=NOW(3) WHERE user_id=?",inv.get("boundUserId"))>0; }
    identityMapper.deleteInvite(id); audit.log(actor().id(),actorName(),"delete_invite","gcw_member_invites",String.valueOf(id),Maps.map("force",force,"deactivated",deactivated));
    return Maps.map("ok",true,"deactivated",deactivated);
  }
  @Transactional public Map<String,Object> importMembers(List<Map<String,Object>> members) {
    return importMembers(members,MembershipLabels.calendarYear());
  }
  @Transactional public Map<String,Object> importMembers(List<Map<String,Object>> members,int batchYear) {
    MembershipLabels.year(batchYear,MembershipLabels.calendarYear());
    member.requirePermission("manage_invites"); member.requirePermission("manage_members"); if (members==null||members.size()>200) throw ApiException.badRequest("too_many_members",ErrorMessages.of("too_many_members"));
    int created=0,index=0; List<Map<String,Object>> items=new ArrayList<>(), skipped=new ArrayList<>();
    for (Map<String,Object> m: members) {
      int row=++index;
      String nm=trim(m.get("display_name")); if (nm.isEmpty()) nm="测试会员"; String ct=PhoneContacts.normalize(m.get("contact")); String rl=trim(m.get("role")); if (rl.isEmpty()) rl="member";
      if (!ct.matches("^1[0-9]{10}$")) { skipped.add(Maps.map("row",row,"display_name",nm,"contact",ct,"reason","请填 11 位手机号，本系统只用手机号登录")); continue; }
      if (!List.of("admin","operator","assistant","member").contains(rl)) { skipped.add(Maps.map("row",row,"display_name",nm,"contact",ct,"reason","角色不在允许范围")); continue; }
      if ("admin".equals(rl)){ try{member.requirePermission("manage_roles");}catch(Exception e){skipped.add(Maps.map("row",row,"display_name",nm,"contact",ct,"reason","当前角色无权发放管理员邀请码"));continue;} }
      if (PhoneContacts.lock(identityMapper).owner(ct,null,null)!=null) { skipped.add(Maps.map("row",row,"display_name",nm,"contact",ct,"reason","手机号已登记，跳过避免重复")); continue; }
      int year;
      try{year=MembershipLabels.year(m.containsKey("member_year")?m.get("member_year"):m.get("memberYear"),batchYear);}
      catch(ApiException e){skipped.add(Maps.map("row",row,"display_name",nm,"contact",ct,"reason",e.getMessage()));continue;}
      int gn=Maps.integer(m.get("group_no"),0); String rights=trim(m.get("rights"));
      Map<String,Object> r=createInviteInternal(nm,rl,year,gn==0?null:gn,rights.isEmpty()?null:rights,ct);
      items.add(Maps.map("code",r.get("code"),"member_no",r.get("member_no"),"display_name",nm,"contact",ct,"role",rl,"member_year",year,"group_no",gn==0?null:gn,"rights",rights.isEmpty()?null:rights)); created++;
    }
    audit.log(actor().id(),actorName(),"import_members","gcw_member_invites",String.valueOf(created),Maps.map("created",created,"skipped",skipped,"member_year",batchYear));
    return Maps.map("ok",true,"created",created,"items",items,"skipped",skipped,"member_year",batchYear);
  }
  private Map<String,Object> createInviteInternal(String nm,String role,int year,Integer groupNo,String rights,String contact) {
    return MemberInvites.create(identityMapper,jdbc,nm,role,year,groupNo,rights,contact);
  }
  @Transactional public Map<String,Object> saveMember(Map<String,Object> p) {
    member.requirePermission("manage_members"); String uid=trim(p.get("user_id")); String ct=PhoneContacts.validate(p.get("contact"),false);
    if (uid.isEmpty()) return createInvite(p);
    PhoneContacts.lock(identityMapper).requireAvailable(ct,uid,null);
    Map<String,Object> cur=identityMapper.findProfileByUserId(uid); if (cur==null) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    Object nameObj=p.containsKey("displayName")?p.get("displayName"):p.get("display_name"); String nm=nameObj==null?Maps.text(cur.get("displayName")):trim(nameObj);
    int year=MembershipLabels.year(p.containsKey("memberYear")?p.get("memberYear"):p.get("member_year"),Maps.integer(cur.get("memberYear"),MembershipLabels.calendarYear()));
    int joined=MembershipLabels.year(p.containsKey("joinedYear")?p.get("joinedYear"):p.get("joined_year"),Maps.integer(cur.get("joinedYear"),year));
    String status=p.get("status")==null?Maps.text(cur.get("status")):trim(p.get("status"));
    if(!List.of("active","paused","expired").contains(status))throw ApiException.badRequest("invalid_status",ErrorMessages.of("invalid_status"));
    String tag=Maps.text(cur.get("customTag"));
    if(!"member".equals(cur.get("role"))&&(p.containsKey("customTag")||p.containsKey("custom_tag")))tag=MembershipLabels.customTag(p.containsKey("customTag")?p.get("customTag"):p.get("custom_tag"));
    int n=jdbc.update("UPDATE gcw_profiles SET display_name=?,status=?,member_year=?,joined_year=?,custom_tag=?,group_no=COALESCE(?,group_no),rights=COALESCE(?,rights),contact=COALESCE(?,contact),updated_at=NOW(3) WHERE user_id=?",
      nm,status,year,joined,tag,Maps.nullableInt(p.get("group_no")),p.get("rights")==null?cur.get("rights"):p.get("rights"),ct.isEmpty()?null:ct,uid);
    if (n==0) throw ApiException.notFound("not_found",ErrorMessages.of("not_found")); int synced=member.syncDisplayNames(uid,nm);
    audit.log(actor().id(),actorName(),"save_member","gcw_profiles",uid,Maps.map("synced",synced,"member_year",year,"joined_year",joined,"custom_tag",tag)); return Maps.map("ok",true,"user_id",uid,"synced",synced);
  }
  @Transactional public Map<String,Object> deactivateMember(String userId) {
    member.requirePermission("manage_members"); String uid=trim(userId);
    if (identityMapper.findProfileByUserId(uid)==null) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    String self=actor().isMemberAccount()?actor().id():null;
    if (actor().isAdminAccount()) {
      var account=adminMapper.findById(Long.parseLong(actor().id()));
      self=account==null?null:Maps.text(account.get("linkedProfileUserId"));
    }
    if (uid.equals(self)) throw ApiException.badRequest("cannot_deactivate_self",ErrorMessages.of("cannot_deactivate_self"));
    jdbc.update("UPDATE gcw_profiles SET status='expired',updated_at=NOW(3) WHERE user_id=?",uid);
    jdbc.update("UPDATE gcw_member_invites SET status='revoked' WHERE bound_user_id=? AND status='bound'",uid);
    audit.log(actor().id(),actorName(),"delete_member","gcw_profiles",uid,Maps.map("action","deactivate_and_unbind"));
    return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> setRole(String userId,String role) {
    member.requirePermission("manage_roles"); if (role==null||!List.of("admin","operator","assistant","member").contains(role)) throw ApiException.badRequest("invalid_role",ErrorMessages.of("invalid_role"));
    int n=jdbc.update("UPDATE gcw_profiles SET role=?,updated_at=NOW(3) WHERE user_id=?",role,userId); if (n==0) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    audit.log(actor().id(),actorName(),"set_role","gcw_profiles",userId,Maps.map("role",role)); return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> bulkMemberYear(int year,List<String> userIds) {
    member.requirePermission("manage_members");MembershipLabels.year(year,MembershipLabels.calendarYear());
    if(userIds==null||userIds.isEmpty()||userIds.size()>5000||userIds.stream().anyMatch(id->id==null||id.isBlank()))
      throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    var ids=userIds.stream().distinct().toList();
    var args=new ArrayList<Object>();args.add(year);args.addAll(ids);
    int rows=jdbc.update("UPDATE gcw_profiles SET member_year=?,updated_at=NOW(3) WHERE role='member' AND status='active' AND user_id IN ("+String.join(",",Collections.nCopies(ids.size(),"?"))+")",args.toArray());
    audit.log(actor().id(),actorName(),"bulk_year","gcw_profiles",String.valueOf(year),Maps.map("year",year,"rows",rows,"user_ids",ids));
    return Maps.map("ok",true,"year",year,"rows",rows);
  }
  @Transactional public Map<String,Object> setPost(long id,Map<String,Object> patch) {
    member.requireStaff(); boolean canPin=hasPerm("pin_post"),canFeat=hasPerm("feature_post"),canMod=hasPerm("moderate_post");
    if(actor().isMemberAccount())member.requireActiveMember();
    if(patch==null||patch.isEmpty()||patch.keySet().stream().anyMatch(k->!List.of("pinned","featured","hidden","visibility","tag","title","body","bodyHtml").contains(k)))
      throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    if(patch.containsKey("visibility")&&!List.of("public","private").contains(Maps.text(patch.get("visibility"))))throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    if (patch.containsKey("pinned")&&!canPin) throw ApiException.forbidden("forbidden_pin",ErrorMessages.of("forbidden_pin"));
    if (patch.containsKey("featured")&&!canFeat) throw ApiException.forbidden("forbidden_feature",ErrorMessages.of("forbidden_feature"));
    boolean mod=patch.keySet().stream().anyMatch(k->List.of("hidden","visibility","tag","title","body","bodyHtml").contains(k)); if (mod&&!canMod) throw ApiException.forbidden("forbidden_moderate",ErrorMessages.of("forbidden_moderate"));
    Map<String,Object> p=mapper.lockPost(id); if (p==null) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_qa_feed WHERE post_id=?",Long.class,id)>0&&patch.keySet().stream().anyMatch(k->!List.of("pinned","featured").contains(k)))throw ApiException.badRequest("qa_review_required","请在答疑管理修改或撤下关联回答。");
    String tag=patch.containsKey("tag")?trim(patch.get("tag")):Maps.text(p.get("tag")); if (patch.containsKey("tag")&&!Maps.flag(Optional.ofNullable(mapper.findTagByLabel(tag)).map(x->x.get("enabled")).orElse(0))) throw ApiException.badRequest("invalid_tag",ErrorMessages.of("invalid_tag"));
    Object html=p.get("bodyHtml"),body=patch.containsKey("body")?trim(patch.get("body")):p.get("body");
    if(patch.containsKey("bodyHtml")){
      if(!"official".equals(p.get("kind")))throw ApiException.badRequest("invalid_post_content","仅团队笔记支持富文本编辑。");
      html=cleanPostHtml(patch.get("bodyHtml"),p.get("bodyHtml"));body=PostRichText.plain(Maps.text(html));
      requirePostBody(Maps.text(body),Maps.text(html));
    }else if(patch.containsKey("body"))html=null;
    jdbc.update("UPDATE gcw_posts SET featured=?,pinned=?,hidden=?,tag=?,title=?,body=?,visibility=?,body_html=?,updated_at=NOW(3) WHERE id=?",
      patch.containsKey("featured")?(Maps.flag(patch.get("featured"))?1:0):(Maps.flag(p.get("featured"))?1:0),patch.containsKey("pinned")?(Maps.flag(patch.get("pinned"))?1:0):(Maps.flag(p.get("pinned"))?1:0),patch.containsKey("hidden")?(Maps.flag(patch.get("hidden"))?1:0):(Maps.flag(p.get("hidden"))?1:0),tag,patch.containsKey("title")?trim(patch.get("title")):p.get("title"),body,patch.containsKey("visibility")?trim(patch.get("visibility")):p.get("visibility"),html,id);
    audit.log(actor().id(),actorName(),"set_post","gcw_posts",String.valueOf(id),patch); return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> commentPost(long postId,String body) {
    member.requirePermission("comment_assignment"); if (body==null||body.trim().isEmpty()) throw ApiException.badRequest("empty_body",ErrorMessages.of("empty_body"));
    Map<String,Object> p=mapper.findPost(postId); if (p==null) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    mapper.setPostFeedback(postId,body.trim(),contentAuthorId()); notificationService.send(Maps.text(p.get("userId")),"成长会团队点评了你的作业",truncate(body.trim(),120),"feedback","post",String.valueOf(postId));
    audit.log(actor().id(),actorName(),"comment_assignment","gcw_posts",String.valueOf(postId),Maps.map("body",body.trim())); return Maps.map("ok",true,"notified",true);
  }
  @Transactional public Map<String,Object> teamPost(String title,String body,boolean pinned) {
    return teamPost(title,body,null,pinned);
  }
  @Transactional public Map<String,Object> teamPost(String title,String body,String bodyHtml,boolean pinned) {
    member.requirePermission("publish_team_post");
    String html=bodyHtml==null?null:cleanPostHtml(bodyHtml,null);
    if(html!=null)body=PostRichText.plain(html);
    if (title==null||title.trim().isEmpty()) throw ApiException.badRequest("title_and_body_required",ErrorMessages.of("title_and_body_required"));
    requirePostBody(body,html);final String text=body==null?"":body.trim();
    String official="强哥思考笔记"; var k=new org.springframework.jdbc.support.GeneratedKeyHolder();
    jdbc.update(con->{var ps=con.prepareStatement("INSERT INTO gcw_posts(user_id,owner_name,tag,title,body,body_html,visibility,kind,pinned) VALUES('official_team','邹小强',?,?,?,?,'public','official',?)",java.sql.Statement.RETURN_GENERATED_KEYS);ps.setString(1,official);ps.setString(2,title.trim());ps.setString(3,text);ps.setString(4,html);ps.setInt(5,pinned?1:0);return ps;},k);
    long id=Objects.requireNonNull(k.getKey()).longValue(); audit.log(actor().id(),actorName(),"publish_team_post","gcw_posts",String.valueOf(id),Maps.map("title",title)); return Maps.map("ok",true,"id",id);
  }
  private String cleanPostHtml(Object value,Object old){
    Set<String> existing=PostRichText.imageKeys(old);
    return PostRichText.clean(value,key->{
      var file=postFiles.findByAccessKey(key);
      return file!=null&&"image".equals(file.get("kind"))&&"public".equals(file.get("visibility"))&&(existing.contains(key)||actor().id().equals(file.get("ownerUserId")));
    });
  }
  private void requirePostBody(String body,String html){
    if((body==null||body.isBlank())&&PostRichText.imageKeys(html).isEmpty())throw ApiException.badRequest("empty_body",ErrorMessages.of("empty_body"));
    if(body!=null&&body.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>65535)throw ApiException.badRequest("invalid_post_content","笔记内容过长，请分篇发布。");
  }
  @Transactional public Map<String,Object> setQuestionStatus(long id,String status) {
    member.requirePermission("manage_questions"); if (status==null||!List.of("已提交","待筛选","已入选","暂缓","已回答").contains(status)) throw ApiException.badRequest("invalid_status",ErrorMessages.of("invalid_status"));
    Map<String,Object> question=mapper.findQuestion(id);
    if(question==null) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    if(question.get("roundId")!=null)throw ApiException.badRequest("qa_review_required","请使用按期答疑管理更新状态。");
    mapper.setQuestionStatus(id,status);
    notificationService.send(Maps.text(question.get("userId")),"你的提问状态更新了","状态已更新为："+status+"，点击查看详情。","question_status","question",String.valueOf(id));
    audit.log(actor().id(),actorName(),"set_question","gcw_questions",String.valueOf(id),Maps.map("status",status,"notified",true)); return Maps.map("ok",true,"notified",true);
  }
  public Map<String,Object> logs(int page,int size,String action,String actorSearch) {
    return logs(page,size,action,actorSearch,null,null,null);
  }
  public Map<String,Object> logs(int page,int size,String action,String search,String actorSearch,String from,String to) {
    member.requirePermission("view_logs"); int sz=Math.min(Math.max(size,1),200),pg=Math.max(page,1),off=(pg-1)*sz;
    String where=" WHERE 1=1"; List<Object> args=new ArrayList<>();
    if (action!=null&&!action.isBlank()) { where+=" AND action LIKE ?"; args.add("%"+action+"%"); }
    if (actorSearch!=null&&!actorSearch.isBlank()) { where+=" AND COALESCE(actor_name,actor_id,'') LIKE ?"; args.add("%"+actorSearch+"%"); }
    if (search!=null&&!search.isBlank()) { where+=" AND (target_table LIKE ? OR target_id LIKE ? OR CAST(detail AS CHAR) LIKE ?)"; for(int i=0;i<3;i++)args.add("%"+search+"%"); }
    if (from!=null&&!from.isBlank()) { where+=" AND created_at>=?"; args.add(logDate(from).atStartOfDay()); }
    if (to!=null&&!to.isBlank()) { where+=" AND created_at<?"; args.add(logDate(to).plusDays(1).atStartOfDay()); }
    int total=Objects.requireNonNull(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs"+where,Integer.class,args.toArray())).intValue();
    List<Map<String,Object>> rows=Maps.camelList(jdbc.queryForList("SELECT id,actor_id,actor_name,action,target_table,target_id,detail,created_at FROM gcw_audit_logs"+where+" ORDER BY created_at DESC LIMIT "+sz+" OFFSET "+off,args.toArray()));
    return Maps.map("page",pg,"size",sz,"total",total,"pages",(int)Math.ceil(total/(double)sz),"items",rows);
  }
  private LocalDate logDate(String value) {
    try { return LocalDate.parse(value); }
    catch (DateTimeException e) { throw ApiException.badRequest("invalid_input","请输入有效的筛选日期。"); }
  }
  @Transactional public Map<String,Object> saveRule(String kind,int points,int dailyCap,boolean enabled) {
    member.requirePermission("manage_rules"); int n=jdbc.update("UPDATE gcw_growth_rules SET points=?,daily_cap=?,enabled=?,updated_at=NOW(3) WHERE kind=?",points,dailyCap,enabled?1:0,kind);
    if (n==0) throw ApiException.notFound("not_found",ErrorMessages.of("not_found")); audit.log(actor().id(),actorName(),"save_rule","gcw_growth_rules",kind,Maps.map("points",points,"dailyCap",dailyCap,"enabled",enabled)); return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> saveBadge(Map<String,Object> p) {
    member.requirePermission("manage_rules"); String key=trim(p.get("key")),name=trim(p.get("name")); if (key.isEmpty()||name.isEmpty()) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    if(badgeThemes!=null)badgeThemes.lockConfiguration();
    boolean exists=mapper.listAllBadges().stream().anyMatch(b->key.equals(b.get("key")));
    int hidden=Maps.flag(p.get("hidden"))?1:0,enabled=exists&&(!p.containsKey("enabled")||Maps.flag(p.get("enabled")))?1:0;
    if(enabled==1&&badgeThemes!=null)badgeThemes.checkEnabledBadge(key);
    Map<String,Object> row=Maps.map("key",key,"name",name,"description",trim(p.get("description")),"icon",trim(p.get("icon")).isEmpty()?"spark":trim(p.get("icon")),"hidden",hidden,"conditionKind",trim(p.get("condition_kind")),"conditionValue",Maps.integer(p.get("condition_value"),1),"sortOrder",Maps.integer(p.get("sort_order"),0),"enabled",enabled);
    mapper.saveBadge(row); audit.log(actor().id(),actorName(),"save_badge","gcw_badges",key,row); return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> savePermission(String role,String key,boolean enabled) {
    member.requirePermission("manage_roles"); if ("admin".equals(role)) throw ApiException.forbidden("forbidden","管理员固定拥有全部权限");
    mapper.upsertPermission(role,key,enabled?1:0); audit.log(actor().id(),actorName(),"save_permission","gcw_role_permissions",role+":"+key,Maps.map("enabled",enabled)); return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> saveAnnouncement(Map<String,Object> p) {
    member.requirePermission("publish_announcement"); String title=trim(p.get("title")),body=trim(p.get("body")),aud=trim(p.get("audience")); if (aud.isEmpty()) aud="all"; String ref=trim(p.containsKey("audienceRef")?p.get("audienceRef"):p.get("audience_ref"));
    if (title.isEmpty()) throw ApiException.badRequest("title_required",ErrorMessages.of("title_required")); if (!List.of("all","group","role","member").contains(aud)) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    if (!"all".equals(aud)&&ref.isEmpty()) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    boolean pub=Maps.flag(p.get("published")); Integer id=Maps.nullableInt(p.get("id")); long saved;
    if (id!=null) { Map<String,Object> row=Maps.map("id",id,"title",title,"body",body,"audience",aud,"audienceRef","all".equals(aud)?null:ref,"published",pub?1:0); if (mapper.updateAnnouncement(row)==0) throw ApiException.notFound("not_found",ErrorMessages.of("not_found")); saved=id; }
    else { Map<String,Object> row=Maps.map("title",title,"body",body,"audience",aud,"audienceRef","all".equals(aud)?null:ref,"published",pub?1:0,"publishedAt",pub?LocalDateTime.now():null,"createdBy",actor().id()); mapper.insertAnnouncement(row); saved=((Number)row.get("id")).longValue(); }
    int targets=0; if (pub) { List<String> ids=mapper.listAudienceUserIds(aud,"all".equals(aud)?null:ref); for (String u: ids) { jdbc.update("INSERT IGNORE INTO gcw_notifications(user_id,title,body,kind,target_type,target_id) VALUES(?,?,?,'announcement','announcement',?)",u,title,body,String.valueOf(saved)); } targets=ids.size(); }
    audit.log(actor().id(),actorName(),"save_announcement","gcw_announcements",String.valueOf(saved),Maps.map("targets",targets)); return Maps.map("ok",true,"id",saved,"targets",targets,"authorName",actorName());
  }
  @Transactional public Map<String,Object> publishAnnouncement(long id,boolean published) {
    member.requirePermission("publish_announcement"); if (mapper.setAnnouncementPublished(id,published?1:0)==0) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    int targets=0; Map<String,Object> a=mapper.findAnnouncement(id);
    if (published&&a!=null) { String aud=Maps.keep(a.get("audience"),"all"); String ref=a.get("audienceRef")==null?null:String.valueOf(a.get("audienceRef")); List<String> ids=mapper.listAudienceUserIds(aud,"all".equals(aud)?null:ref); for(String u:ids) jdbc.update("INSERT IGNORE INTO gcw_notifications(user_id,title,body,kind,target_type,target_id) VALUES(?,?,?,'announcement','announcement',?)",u,a.get("title"),a.get("body"),String.valueOf(id)); targets=ids.size(); }
    audit.log(actor().id(),actorName(),"publish_announcement","gcw_announcements",String.valueOf(id),Maps.map("published",published,"targets",targets)); return Maps.map("ok",true,"targets",targets);
  }
  @Transactional public Map<String,Object> saveFeedback(Map<String,Object> p) {
    member.requirePermission("manage_feedback"); String uid=trim(p.get("user_id")),body=trim(p.get("body")); if (uid.isEmpty()||body.isEmpty()) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    String source=trim(p.get("source")); if (source.isEmpty()) source="人工编辑"; if (source.toLowerCase(Locale.ROOT).contains("ai")||source.contains("自动")) throw ApiException.badRequest("source_must_be_human",ErrorMessages.of("source_must_be_human"));
    Integer id=Maps.nullableInt(p.get("id")); Map<String,Object> row=Maps.map("id",id,"userId",uid,"title",trim(p.get("title")).isEmpty()?"我的成长反馈":trim(p.get("title")),"body",body,"source",source,"status",trim(p.get("status")).isEmpty()?"draft":trim(p.get("status")),"authorId",actor().id());
    long saved; if (id!=null) { if (mapper.updateFeedback(row)==0) throw ApiException.notFound("not_found",ErrorMessages.of("not_found")); saved=id; } else { mapper.insertFeedback(row); saved=((Number)row.get("id")).longValue(); }
    audit.log(actor().id(),actorName(),"save_feedback","gcw_growth_feedback",String.valueOf(saved),Maps.map("user_id",uid)); return Maps.map("ok",true,"id",saved);
  }
  @Transactional public Map<String,Object> publishFeedback(long id) {
    member.requirePermission("manage_feedback"); Map<String,Object> f=mapper.findFeedback(id); if (f==null) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    mapper.publishFeedback(id); notificationService.send(Maps.text(f.get("userId")),"你的成长反馈已发布",Maps.keep(f.get("title"),"我的成长反馈"),"feedback","growth_feedback",String.valueOf(id));
    audit.log(actor().id(),actorName(),"publish_feedback","gcw_growth_feedback",String.valueOf(id),null); return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> answerQuestion(long id,String body) { return member.answerQuestion(id,body,contentAuthorId(),actorName()); }
  private boolean hasPerm(String key) { AuthPrincipal p=actor(); return "admin".equals(p.role())||mapper.listEnabledPermissions(p.role()).contains(key); }
  private static String trim(Object v){return v==null?"":String.valueOf(v).trim();}
  private static String truncate(String s,int n){return s==null?"":(s.length()<=n?s:s.substring(0,n));}

  @Transactional public Map<String,Object> saveYear(int year,String theme,boolean active) {
    member.requirePermission("manage_years");
    if (year<2000||year>2100) throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    jdbc.update("INSERT INTO gcw_years(year,annual_theme,status) VALUES(?,?,?) ON DUPLICATE KEY UPDATE annual_theme=COALESCE(VALUES(annual_theme),annual_theme),status=VALUES(status)",year,theme==null||theme.isEmpty()?null:theme,active?"active":"archived");
    audit.log(actor().id(),actorName(),"save_year","gcw_years",String.valueOf(year),Maps.map("annualTheme",theme)); return Maps.map("ok",true);
  }
  @Transactional public Map<String,Object> setActiveYear(int year) {
    member.requirePermission("manage_years");
    if (jdbc.queryForObject("SELECT COUNT(*) FROM gcw_years WHERE year=?",Integer.class,year)==0) throw ApiException.notFound("not_found",ErrorMessages.of("not_found"));
    jdbc.update("UPDATE gcw_years SET status='active' WHERE year=?",year);
    audit.log(actor().id(),actorName(),"set_active_year","gcw_years",String.valueOf(year),null); return Maps.map("ok",true);
  }
  public Map<String,Object> courseStats() {
    member.requirePermission("view_course_stats");
    long viewUsers=Objects.requireNonNull(jdbc.queryForObject("SELECT COUNT(DISTINCT user_id) FROM gcw_course_views",Long.class)).longValue();
    long viewTimes=Objects.requireNonNull(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_course_view_events",Long.class)).longValue();
    long videoCompleted=Objects.requireNonNull(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_course_views WHERE completed=1",Long.class)).longValue();
    java.math.BigDecimal watched=Objects.requireNonNull(jdbc.queryForObject("SELECT COALESCE(SUM(watched_seconds),0) FROM gcw_course_views",java.math.BigDecimal.class));
    Map<String,Object> overall=Maps.map("courseCount",mapper.countCourses(),"publishedCount",mapper.countPublishedCourses(),"viewUsers",viewUsers,"viewTimes",viewTimes,"completedCount",mapper.countCompletions(),"videoCompletedCount",videoCompleted,"watchedSeconds",watched,"assignmentCount",mapper.countAssignments(),"commentedCount",mapper.countAssignments()-mapper.countPendingFeedback(),"featuredCount",mapper.countFeaturedPosts());
    return Maps.map("overall",overall,"courses",Maps.camelList(mapper.courseStats()),"daily",dailyStats(),"recent",recentStats());
  }

  private List<Map<String,Object>> dailyStats() {
    List<Map<String,Object>> out=new ArrayList<>();
    java.time.LocalDate today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
    for (int i=6;i>=0;i--) {
      java.time.LocalDate d=today.minusDays(i);
      Integer pv=Objects.requireNonNull(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_course_view_events WHERE DATE(created_at)=?",Integer.class,d));
      Integer uv=Objects.requireNonNull(jdbc.queryForObject("SELECT COUNT(DISTINCT user_id) FROM gcw_course_view_events WHERE DATE(created_at)=?",Integer.class,d));
      out.add(Maps.map("day",d.toString(),"pv",pv,"uv",uv));
    }
    return out;
  }
  private List<Map<String,Object>> recentStats() {
    return Maps.camelList(jdbc.queryForList("SELECT COALESCE(p.display_name,v.user_id) AS name,c.title AS course,v.view_count AS viewCount,COALESCE(v.watched_seconds,0) AS watchedSeconds,v.completed,v.last_viewed_at AS lastViewedAt FROM gcw_course_views v LEFT JOIN gcw_courses c ON c.id=v.course_id LEFT JOIN gcw_profiles p ON p.user_id=v.user_id ORDER BY v.last_viewed_at DESC LIMIT 20"));
  }

  @Transactional public Map<String,Object> exportCsv(String kind) {return exportCsv(kind,null);}
  @Transactional public Map<String,Object> exportCsv(String kind,Integer year) {
    member.requirePermission("export_csv"); StringBuilder csv=new StringBuilder("\ufeff");int rows=0,cy=MembershipLabels.calendarYear();
    if(year!=null)MembershipLabels.year(year,cy);
    if ("members".equals(kind)) {
      csv.append("会员编号,昵称,角色,联系方式,年度,加入年份,参加年数,对外标签,状态,小组,权益说明\n");
      for (Map<String,Object> row: identityMapper.listProfiles()) {
        int joined=Maps.integer(row.get("joinedYear"),cy),memberYear=Maps.integer(row.get("memberYear"),cy);
        if(year!=null&&"member".equals(row.get("role"))&&!(year<cy?joined<=year:memberYear==year))continue;
        csv.append(csvRow(row.get("memberNo"),row.get("displayName"),row.get("role"),row.get("contact"),year!=null&&year<cy?year:memberYear,row.get("joinedYear"),MembershipLabels.tier(row.get("joinedYear")).get("years"),MembershipLabels.displayTag(row),row.get("status"),row.get("groupNo"),row.get("rights"))).append("\n");rows++;
      }
    } else if ("invites".equals(kind)) {
      csv.append("会员编号,姓名,角色,年度,手机号\n");
      Map<String,String> roles=Map.of("admin","管理员","operator","运营","assistant","助教","member","会员");
      for (Map<String,Object> row: identityMapper.listInvites(null))if("pending".equals(row.get("status"))) {csv.append(csvRow(row.get("memberNo"),row.get("displayName"),roles.getOrDefault(Maps.text(row.get("role")),Maps.text(row.get("role"))),row.get("memberYear"),row.get("contact"))).append("\n");rows++;}
    } else if ("courses".equals(kind)) {
      csv.append("课程ID,年度,月份,课程名称,已发布,排序,学习人数,打开次数,自报完成,真实完播,作业提交,已点评,精选\n");
      for (Map<String,Object> c: mapper.courseStats()) {csv.append(csvRow(c.get("id"),c.get("year"),c.get("month"),c.get("title"),c.get("published"),c.get("sortOrder"),c.get("viewUsers"),c.get("viewTimes"),c.get("completions"),c.get("videoCompletions"),c.get("assignments"),c.get("commentedAssignments"),c.get("featuredAssignments"))).append("\n");rows++;}
    } else if ("assignments".equals(kind)) {
      csv.append("作业ID,会员,课程,标签,可见范围,精选,团队点评,点评人,提交时间\n");
      for (Map<String,Object> p: mapper.listAdminPosts("assignment",null,null,10000,0,null)) {csv.append(csvRow(p.get("id"),p.get("ownerName"),p.get("courseId"),p.get("tag"),p.get("visibility"),p.get("featured"),p.get("feedback"),displayNameByUserId(Maps.text(p.get("feedbackBy"))),Maps.dateValue(p.get("createdAt")))).append("\n");rows++;}
    } else throw ApiException.badRequest("invalid_input",ErrorMessages.of("invalid_input"));
    String date=LocalDate.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.BASIC_ISO_DATE);
    audit.log(actor().id(),actorName(),"export_csv","gcw_profiles",kind,Maps.map("kind",kind,"rows",rows,"year",year));
    return Maps.map("ok",true,"kind",kind,"rows",rows,"csv",csv.toString(),"filename","growth-club-"+kind+("members".equals(kind)&&year!=null?"-"+year:"")+"-"+date+".csv");
  }
  private String csvRow(Object... values){StringBuilder b=new StringBuilder();for(int i=0;i<values.length;i++){if(i>0)b.append(',');String v=values[i]==null?"":String.valueOf(values[i]);b.append('"').append(v.replace("\"","\"\"")).append('"');}return b.toString();}
  private static final List<String> BADGE_THEME_TABLES=List.of("gcw_badge_themes","gcw_badge_theme_images","gcw_badge_theme_slots","gcw_badge_theme_imports");
  private static final List<String> APPEARANCE_TABLES=List.of("gcw_appearance_themes","gcw_appearance_images");
  private static final List<String> PUBLIC_TABLES=List.of("gcw_public_contents","gcw_public_images","gcw_public_content_images");
  private static final List<String> QA_TABLES=List.of("gcw_qa_rounds","gcw_qa_control","gcw_qa_materials","gcw_qa_feedback","gcw_qa_feed","gcw_qa_events");
  private static final List<String> VOD_TABLES=List.of("gcw_vod_environment","gcw_vod_assets","gcw_video_imports","gcw_vod_parts","gcw_vod_events");
  private static final List<String> MEMBERSHIP_TABLES=List.of("gcw_wechat_identities","gcw_verified_phone_identities","gcw_membership_applications");
  private static final List<String> BACKUP_TABLES=List.of("gcw_years","gcw_member_groups","gcw_profiles","gcw_member_invites","gcw_file_blobs","gcw_files","gcw_media_assets","gcw_media_variants","gcw_media_uploads","gcw_media_parts","gcw_month_themes","gcw_courses","gcw_course_attachments","gcw_assignment_templates","gcw_growth_rules","gcw_badges","gcw_badge_themes","gcw_badge_theme_images","gcw_badge_theme_slots","gcw_badge_theme_imports","gcw_posts","gcw_learning_progress","gcw_weekly_reviews","gcw_qa_rounds","gcw_qa_control","gcw_questions","gcw_qa_materials","gcw_qa_feedback","gcw_qa_feed","gcw_qa_events","gcw_answers","gcw_post_likes","gcw_post_comments","gcw_post_bookmarks","gcw_review_questions","gcw_announcements","gcw_notifications","gcw_growth_feedback","gcw_points_ledger","gcw_user_badges","gcw_badge_boxes","gcw_activity_log","gcw_audit_logs","gcw_app_config","gcw_role_permissions","gcw_tags","gcw_course_views","gcw_course_view_events","gcw_user_prefs","gcw_media_deletions");
  @Transactional(readOnly=true) public Map<String,Object> exportBackup() {
    member.requirePermission("export_backup"); Map<String,Object> tables=new LinkedHashMap<>(),counts=new LinkedHashMap<>();
    for (String t: BACKUP_TABLES) { List<Map<String,Object>> rows=jdbc.queryForList("SELECT * FROM "+t); tables.put(t,Maps.jsonList(rows)); counts.put(t,rows.size()); }
    for(String t:APPEARANCE_TABLES){var rows=jdbc.queryForList("SELECT * FROM "+t);tables.put(t,Maps.jsonList(rows));counts.put(t,rows.size());}
    for(String t:PUBLIC_TABLES){var rows=jdbc.queryForList("SELECT * FROM "+t);tables.put(t,Maps.jsonList(rows));counts.put(t,rows.size());}
    for(String t:VOD_TABLES){var rows=jdbc.queryForList("SELECT * FROM "+t);tables.put(t,Maps.jsonList(rows));counts.put(t,rows.size());}
    for(String t:MEMBERSHIP_TABLES){var rows=jdbc.queryForList("SELECT * FROM "+t);tables.put(t,Maps.jsonList(rows));counts.put(t,rows.size());}
    return Maps.map("exportedAt",LocalDateTime.now().toString(),"application","growth-club-workbuddy","schemaVersion","2.11","counts",counts,"tables",tables);
  }
  public Map<String,Object> restorePreview(Map<String,Object> backup) {
    member.requirePermission("export_backup"); Map<String,Object> expected=backup.get("counts") instanceof Map<?,?> m?castMap(m):Map.of(); Map<String,Object> current=new LinkedHashMap<>(); List<Map<String,Object>> tables=new ArrayList<>();
    for (String k: java.util.stream.Stream.concat(BACKUP_TABLES.stream(),APPEARANCE_TABLES.stream()).toList()) { int cur=tableCount(k); current.put(k,cur); int exp=Maps.integer(expected.get(k),0); tables.add(Maps.map("table",k,"backup",exp,"current",cur,"diff",exp-cur)); }
    for(String k:PUBLIC_TABLES){int cur=tableCount(k),exp=Maps.integer(expected.get(k),0);current.put(k,cur);tables.add(Maps.map("table",k,"backup",exp,"current",cur,"diff",exp-cur));}
    for(String k:VOD_TABLES){int cur=tableCount(k),exp=Maps.integer(expected.get(k),0);current.put(k,cur);tables.add(Maps.map("table",k,"backup",exp,"current",cur,"diff",exp-cur));}
    for(String k:MEMBERSHIP_TABLES){int cur=tableCount(k),exp=Maps.integer(expected.get(k),0);tables.add(Maps.map("table",k,"backup",exp,"current",cur,"diff",exp-cur));current.put(k,cur);}
    return Maps.map("schemaVersion",backup.get("schemaVersion"),"exportedAt",backup.get("exportedAt"),"application",backup.get("application"),"tables",tables,"currentCounts",current,"expectedCounts",expected);
  }
  @Transactional public Map<String,Object> restoreBackup(Map<String,Object> backup) {
    member.requirePermission("export_backup"); String ver=String.valueOf(backup.get("schemaVersion"));
    if (!List.of("1.1.0","1.2.0","2.0","2.1","2.2","2.3","2.4","2.5","2.6","2.7","2.8","2.9","2.10","2.11").contains(ver)) throw ApiException.badRequest("unsupported_schema_version",ErrorMessages.of("unsupported_schema_version"));
    if (!(backup.get("tables") instanceof Map<?,?> raw)) throw ApiException.badRequest("missing_tables",ErrorMessages.of("missing_tables"));
    Map<String,Object> tables=castMap(raw), before=exportCounts();
    boolean hasMembership="2.11".equals(ver);
    if(hasMembership&&MEMBERSHIP_TABLES.stream().anyMatch(t->!(tables.get(t) instanceof List<?>)))throw ApiException.badRequest("membership_backup_invalid","备份缺少会员申请或微信身份绑定。");
    boolean containsManualProfiles=tables.get("gcw_profiles") instanceof List<?> profiles&&profiles.stream().anyMatch(row->row instanceof Map<?,?> profile&&("MANUAL_REVIEW".equals(profile.get("membership_method"))||profile.get("membership_application_id")!=null));
    if(!hasMembership&&(containsManualProfiles||tableCount("gcw_membership_applications")>0||jdbc.queryForObject("SELECT COUNT(*) FROM gcw_profiles WHERE membership_method='MANUAL_REVIEW'",Integer.class)>0||MEMBERSHIP_TABLES.stream().anyMatch(tables::containsKey)))throw ApiException.badRequest("membership_backup_required","人工审批身份或申请需要完整新版备份，不能使用旧格式恢复。");
    boolean hasVod=List.of("2.9","2.10","2.11").contains(ver);
    validateVodBackup(tables,hasVod);
    boolean hasPublic=List.of("2.8","2.9","2.10","2.11").contains(ver);
    if(hasPublic&&PUBLIC_TABLES.stream().anyMatch(t->!(tables.get(t) instanceof List<?>)))throw ApiException.badRequest("invalid_input","新版备份必须包含完整公开内容及图片关联。");
    if(!hasPublic&&(PUBLIC_TABLES.stream().anyMatch(tables::containsKey)||PUBLIC_TABLES.stream().anyMatch(t->tableCount(t)>0)))throw ApiException.badRequest("public_backup_required","当前已有公开内容或图片，请使用完整新版备份；旧版备份仅可在无公开内容的隔离环境恢复。");
    boolean hasFiles=tables.containsKey("gcw_files"), hasBlobs=tables.containsKey("gcw_file_blobs");
    if (hasFiles!=hasBlobs || (List.of("2.1","2.2","2.3","2.4","2.5","2.6","2.7","2.8","2.9","2.10","2.11").contains(ver)&&!hasFiles)
        || (hasFiles&&(!(tables.get("gcw_files") instanceof List<?>)||!(tables.get("gcw_file_blobs") instanceof List<?>))))
      throw ApiException.badRequest("invalid_input","文件备份必须同时包含上传记录和实体文件记录。");
    if ((List.of("2.2","2.3","2.4","2.5","2.6","2.7","2.8","2.9","2.10","2.11").contains(ver)&&!tables.containsKey("gcw_user_prefs")) || (tables.containsKey("gcw_user_prefs")&&!(tables.get("gcw_user_prefs") instanceof List<?>)))
      throw ApiException.badRequest("invalid_input","新版备份需要包含会员提醒偏好记录。");
    boolean hasMedia=List.of("2.3","2.4","2.5","2.6","2.7","2.8","2.9","2.10","2.11").contains(ver);
    boolean hasThemes=List.of("2.5","2.6","2.7","2.8","2.9","2.10","2.11").contains(ver),hasAppearance=List.of("2.6","2.7","2.8","2.9","2.10","2.11").contains(ver);
    if(hasAppearance&&APPEARANCE_TABLES.stream().anyMatch(t->!(tables.get(t) instanceof List<?>)))throw ApiException.badRequest("invalid_input","新版备份必须包含完整皮肤元数据。");
    if(!hasAppearance&&APPEARANCE_TABLES.stream().anyMatch(tables::containsKey))throw ApiException.badRequest("invalid_input","皮肤备份版本不匹配。");
    if(hasThemes&&BADGE_THEME_TABLES.stream().anyMatch(t->!(tables.get(t) instanceof List<?>)))throw ApiException.badRequest("invalid_input","新版备份必须完整包含徽章主题元数据；图片字节需单独备份。");
    if(!hasThemes&&BADGE_THEME_TABLES.stream().anyMatch(tables::containsKey))throw ApiException.badRequest("invalid_input","徽章主题备份版本不匹配。");
    List<String> mediaTables=List.of("gcw_media_assets","gcw_media_variants","gcw_media_uploads","gcw_media_parts");
    if(hasMedia&&mediaTables.stream().anyMatch(t->!(tables.get(t) instanceof List<?>)))
      throw ApiException.badRequest("invalid_input","新版备份必须完整包含媒体资源、上传会话和分片元数据；视频字节需单独备份。");
    if(!hasMedia&&mediaTables.stream().anyMatch(tables::containsKey))throw ApiException.badRequest("invalid_input","媒体备份版本不匹配。");
    if(!hasMedia&&tableCount("gcw_media_assets")>0){tables.remove("gcw_files");tables.remove("gcw_file_blobs");hasFiles=false;}
    boolean hasQa=List.of("2.7","2.8","2.9","2.10","2.11").contains(ver);
    if(hasQa&&QA_TABLES.stream().anyMatch(t->!(tables.get(t) instanceof List<?>)))throw ApiException.badRequest("invalid_input","新版备份必须包含完整答疑期、资料、反馈和通知记录。");
    if(!hasQa&&QA_TABLES.stream().anyMatch(tables::containsKey))throw ApiException.badRequest("invalid_input","答疑备份版本不匹配。");
    if(!hasQa&&tableCount("gcw_qa_rounds")>0)throw ApiException.badRequest("qa_backup_required","当前已有按期答疑数据，旧备份缺少关联记录。请先导出完整备份，在空的隔离环境恢复旧版本。");
    if(List.of("2.10","2.11").contains(ver)&&!(tables.get("gcw_media_deletions") instanceof List<?>))throw ApiException.badRequest("media_backup_invalid","新版备份必须包含视频清理记录。");if(mediaRestore!=null)mediaRestore.begin();
    jdbc.queryForList("SELECT id FROM gcw_qa_control WHERE id=1 FOR UPDATE");
    if(badgeThemes!=null)badgeThemes.lockConfiguration();
    if(appearance!=null)appearance.lockConfiguration();
    identityMapper.lockIdentityChanges();
    jdbc.execute("SET FOREIGN_KEY_CHECKS=0");
    try {
      if(hasMembership)for(String t:MEMBERSHIP_TABLES.reversed())jdbc.update("DELETE FROM "+t);
      jdbc.update("DELETE FROM gcw_media_deletions");if(hasVod)for(String t:VOD_TABLES.reversed())jdbc.update("DELETE FROM "+t);
      if(hasPublic)for(String t:List.of("gcw_public_content_images","gcw_public_images","gcw_public_contents"))jdbc.update("DELETE FROM "+t);
      jdbc.update("DELETE FROM gcw_appearance_images");jdbc.update("DELETE FROM gcw_appearance_themes");
      jdbc.update("DELETE FROM gcw_badge_theme_imports");jdbc.update("DELETE FROM gcw_badge_theme_slots");jdbc.update("DELETE FROM gcw_badge_theme_images");jdbc.update("DELETE FROM gcw_badge_themes");
      jdbc.update("DELETE FROM gcw_media_grants");jdbc.update("DELETE FROM gcw_media_writes");
      if(hasFiles||tables.containsKey("gcw_courses"))jdbc.update("DELETE FROM gcw_course_attachments");
      if(hasQa)for(String t:List.of("gcw_qa_events","gcw_qa_feed","gcw_qa_feedback","gcw_qa_materials","gcw_qa_control","gcw_qa_rounds"))jdbc.update("DELETE FROM "+t);
      if(hasMedia){jdbc.update("DELETE FROM gcw_media_parts");jdbc.update("DELETE FROM gcw_media_uploads");jdbc.update("DELETE FROM gcw_media_variants");jdbc.update("DELETE FROM gcw_media_assets");}
      if (hasFiles) { jdbc.update("DELETE FROM gcw_files"); jdbc.update("DELETE FROM gcw_file_blobs"); }
      if (tables.containsKey("gcw_user_prefs")) jdbc.update("DELETE FROM gcw_user_prefs");
      for (String t: List.of("gcw_course_view_events","gcw_course_views","gcw_post_bookmarks","gcw_post_likes","gcw_post_comments","gcw_answers","gcw_weekly_reviews","gcw_notifications","gcw_points_ledger","gcw_user_badges","gcw_badge_boxes","gcw_activity_log","gcw_growth_feedback","gcw_audit_logs","gcw_app_config","gcw_growth_rules","gcw_badges","gcw_learning_progress","gcw_assignment_templates","gcw_posts","gcw_questions","gcw_announcements","gcw_review_questions","gcw_courses","gcw_month_themes","gcw_member_invites","gcw_profiles","gcw_member_groups","gcw_years","gcw_role_permissions","gcw_tags")) { if (tables.containsKey(t)) jdbc.update("DELETE FROM "+t); }
      for (String t: BACKUP_TABLES) if (tables.get(t) instanceof List<?> list) for (Object obj: list) if (obj instanceof Map<?,?> mm) insertBackupRow(t,castMap(mm));
      if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_course_attachments a LEFT JOIN gcw_courses c ON c.id=a.course_id LEFT JOIN gcw_files f ON f.id=a.file_id WHERE c.id IS NULL OR f.id IS NULL OR f.visibility<>'private' OR f.owner_user_id NOT LIKE 'course-materials:%'",Integer.class)>0)throw ApiException.badRequest("invalid_attachment_backup","课程附件备份关联无效。");
      for(String t:APPEARANCE_TABLES)if(tables.get(t) instanceof List<?> list)for(Object obj:list)if(obj instanceof Map<?,?> mm)insertBackupRow(t,castMap(mm));
      for(String t:PUBLIC_TABLES)if(tables.get(t) instanceof List<?> list)for(Object obj:list)if(obj instanceof Map<?,?> mm)insertBackupRow(t,castMap(mm));
      if(hasVod)for(String t:VOD_TABLES)if(tables.get(t) instanceof List<?> list)for(Object obj:list)if(obj instanceof Map<?,?> mm)insertBackupRow(t,castMap(mm));
      if(hasMembership){
        for(String t:MEMBERSHIP_TABLES)for(Object obj:(List<?>)tables.get(t))insertBackupRow(t,castMap((Map<?,?>)obj));
        if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_profiles p WHERE p.membership_method='MANUAL_REVIEW' AND (NOT EXISTS(SELECT 1 FROM gcw_wechat_identities w WHERE w.user_id=p.user_id) OR NOT EXISTS(SELECT 1 FROM gcw_membership_applications a WHERE a.id=p.membership_application_id AND a.status='APPROVED' AND a.member_user_id=p.user_id))",Integer.class)>0)throw ApiException.badRequest("membership_backup_invalid","人工审批会员绑定不完整。");
      }
      if(hasPublic)validatePublicRestored();
      var permissions=mapper.listPermissions();
      for(String role:List.of("admin","operator","assistant","member"))if(permissions.stream().noneMatch(p->role.equals(p.get("role"))&&"manage_public_content".equals(p.get("permKey"))))mapper.upsertPermission(role,"manage_public_content",List.of("admin","operator").contains(role)?1:0);
      validateQaRestored();
      if(badgeThemes!=null)badgeThemes.validateRestoredConfiguration(hasThemes);
      if(appearance!=null)appearance.validateRestoredConfiguration(hasAppearance);
      jdbc.update("UPDATE gcw_profiles SET archive=JSON_SET(archive,'$.goalsByYear',JSON_OBJECT(CAST(YEAR(CONVERT_TZ(UTC_TIMESTAMP(),'+00:00','+08:00')) AS CHAR),JSON_EXTRACT(archive,'$.goals'))) WHERE JSON_TYPE(JSON_EXTRACT(archive,'$.goals'))='ARRAY' AND NOT JSON_CONTAINS_PATH(archive,'one','$.goalsByYear')");
      if(deletions!=null)deletions.validateRestored();if(mediaRestore!=null)mediaRestore.invalidateRestoredSessions();
    } finally { jdbc.execute("SET FOREIGN_KEY_CHECKS=1"); }
    Map<String,Object> counts=exportCounts(); audit.log(actor().id(),actorName(),"import_backup","gcw_app_config",ver,Maps.map("beforeCounts",before,"expectedCounts",backup.get("counts")));
    return Maps.map("ok",true,"schemaVersion",ver,"counts",counts,"beforeCounts",before,"expectedCounts",backup.get("counts"));
  }
  private Map<String,Object> exportCounts(){Map<String,Object> c=new LinkedHashMap<>();for(String t:BACKUP_TABLES)c.put(t,tableCount(t));for(String t:APPEARANCE_TABLES)c.put(t,tableCount(t));for(String t:PUBLIC_TABLES)c.put(t,tableCount(t));for(String t:VOD_TABLES)c.put(t,tableCount(t));for(String t:MEMBERSHIP_TABLES)c.put(t,tableCount(t));return c;}
  @org.springframework.beans.factory.annotation.Autowired private com.growthclub.vod.VodProperties vodProperties;
  private void validateVodBackup(Map<String,Object> tables,boolean included){
    if(!included){
      if(VOD_TABLES.stream().anyMatch(tables::containsKey)||tableCount("gcw_vod_assets")>0)throw ApiException.badRequest("vod_backup_required","当前存在 VOD 资源，请使用包含完整 VOD 数据的新版备份。");
      return;
    }
    if(VOD_TABLES.stream().anyMatch(t->!(tables.get(t) instanceof List<?>)))throw ApiException.badRequest("vod_backup_invalid","VOD 备份数据不完整。");
    var bindings=(List<?>)tables.get("gcw_vod_environment");var assets=(List<?>)tables.get("gcw_vod_assets");
    if(bindings.isEmpty()&&VOD_TABLES.stream().allMatch(t->((List<?>)tables.get(t)).isEmpty()))return;
    if(bindings.size()!=1||!(bindings.getFirst() instanceof Map<?,?> binding)||vodProperties==null
        ||!vodProperties.environment().equals(binding.get("environment"))||!vodProperties.appId().equals(binding.get("app_id")))
      throw ApiException.badRequest("vod_environment_mismatch","备份中的 VOD 环境与当前配置不一致，恢复已停止。");
    for(var value:assets)if(!(value instanceof Map<?,?> a)||!vodProperties.environment().equals(a.get("environment"))||!vodProperties.appId().equals(a.get("app_id")))throw ApiException.badRequest("vod_environment_mismatch","备份中含有其他环境的视频资源。");
    var assetIds=new HashSet<String>();var importIds=new HashSet<String>();var importedAssets=new HashSet<String>();var videoIds=new HashSet<String>();
    var localAssets=new HashSet<String>();var linkedUploads=new HashSet<String>();
    var uploadsById=new HashMap<String,Map<?,?>>();
    for(var value:(List<?>)tables.getOrDefault("gcw_media_uploads",List.of()))if(value instanceof Map<?,?> u)uploadsById.put(Maps.text(u.get("id")),u);
    for(var value:assets){var a=(Map<?,?>)value;if(!assetIds.add(Maps.text(a.get("id")))||!Set.of("IMPORTING","READY","FAILED","CANCELLED","DELETING","DELETED","CLOUD_DELETED","UNAVAILABLE").contains(Maps.text(a.get("state"))))throw ApiException.badRequest("vod_backup_invalid","VOD 备份含有重复资源或无效状态。");if(a.get("video_id")!=null)videoIds.add(Maps.text(a.get("video_id")));}
    for(var value:assets){
      var a=(Map<?,?>)value;String source=Maps.keep(a.get("source_type"),"TENCENT_MEETING");
      if("LOCAL_UPLOAD".equals(source)&&a.get("meeting_record_id")==null&&a.get("record_file_id")==null)localAssets.add(Maps.text(a.get("id")));
      else if(!"TENCENT_MEETING".equals(source)||a.get("meeting_record_id")==null||a.get("record_file_id")==null)throw ApiException.badRequest("vod_backup_invalid","VOD 视频来源无效。");
    }
    for(var value:(List<?>)tables.get("gcw_video_imports")){
      if(!(value instanceof Map<?,?> item)||!vodProperties.environment().equals(item.get("environment"))||!assetIds.contains(Maps.text(item.get("asset_id")))
          ||!importIds.add(Maps.text(item.get("id")))||!importedAssets.add(Maps.text(item.get("asset_id")))
          ||!("growth-"+vodProperties.environment()+"-"+item.get("asset_id")).equals(item.get("reference_id")))throw ApiException.badRequest("vod_backup_invalid","VOD 导入任务归属或资源关联无效。");
      if(!Set.of("WAITING_UPLOAD","ASSEMBLING","QUEUED","DOWNLOADING","UPLOADING","TRANSCODING","READY","PAUSED","FAILED","CANCELLED","DELETING").contains(Maps.text(item.get("state"))))throw ApiException.badRequest("vod_backup_invalid","VOD 导入任务状态无效。");
      boolean local=localAssets.contains(Maps.text(item.get("asset_id")));
      if(local){
        String session=Maps.text(item.get("local_upload_id"));var u=uploadsById.get(session);
        if(u==null||!linkedUploads.add(session)||!"VOD_IMPORT".equals(u.get("purpose"))||!Maps.text(u.get("owner_id")).startsWith("vod-local:"+vodProperties.environment()+":")
            ||!Maps.text(u.get("expected_size")).equals(Maps.text(item.get("expected_bytes")))||!Objects.equals(u.get("storage_location_id"),item.get("storage_location_id")))throw ApiException.badRequest("vod_backup_invalid","本地 VOD 上传关联或文件信息无效。");
      }else if(item.get("local_upload_id")!=null||Set.of("WAITING_UPLOAD","ASSEMBLING").contains(Maps.text(item.get("state"))))throw ApiException.badRequest("vod_backup_invalid","腾讯会议任务不能关联本地上传。");
    }
    if(!importedAssets.equals(assetIds))throw ApiException.badRequest("vod_backup_invalid","VOD 资源缺少对应导入任务。");
    for(var value:(List<?>)tables.get("gcw_vod_parts"))if(!(value instanceof Map<?,?> part)||!importIds.contains(Maps.text(part.get("import_id"))))throw ApiException.badRequest("vod_backup_invalid","VOD 分片关联无效。");
    for(var value:(List<?>)tables.get("gcw_vod_events"))if(!(value instanceof Map<?,?> event)||!vodProperties.environment().equals(event.get("environment"))||!videoIds.contains(Maps.text(event.get("video_id"))))throw ApiException.badRequest("vod_backup_invalid","VOD 事件归属或资源关联无效。");
    for(var value:(List<?>)tables.getOrDefault("gcw_courses",List.of()))if(value instanceof Map<?,?> course&&course.get("vod_asset_id")!=null&&!assetIds.contains(Maps.text(course.get("vod_asset_id"))))throw ApiException.badRequest("vod_backup_invalid","课程关联的 VOD 视频缺失。");
  }
  private void validatePublicRestored(){
    String error="公开内容备份图片关联不完整，恢复已回滚。";
    if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_public_images i LEFT JOIN gcw_files f ON f.id=i.file_id WHERE f.id IS NULL OR f.owner_user_id<>'public-content' OR f.visibility<>'private' OR f.kind<>'image'",Long.class)>0
      ||jdbc.queryForObject("SELECT COUNT(*) FROM gcw_public_content_images r LEFT JOIN gcw_public_contents c ON c.id=r.content_id LEFT JOIN gcw_public_images i ON i.id=r.image_id WHERE c.id IS NULL OR i.id IS NULL OR r.version_kind NOT IN ('draft','published')",Long.class)>0)throw ApiException.badRequest("invalid_public_backup",error);
    for(var content:jdbc.queryForList("SELECT * FROM gcw_public_contents")){
      if(!List.of("course","qa").contains(Maps.text(content.get("type"))))throw ApiException.badRequest("invalid_public_backup",error);
      for(String kind:List.of("draft","published")){
        Object raw=content.get(kind);Map<String,Object> doc=raw==null?Map.of():json.read(raw instanceof byte[] bytes?new String(bytes,java.nio.charset.StandardCharsets.UTF_8):String.valueOf(raw),Map.class,null);
        if(doc==null||("draft".equals(kind)&&raw==null))throw ApiException.badRequest("invalid_public_backup",error);
        Set<Long> actual=new LinkedHashSet<>(jdbc.queryForList("SELECT image_id FROM gcw_public_content_images WHERE content_id=? AND version_kind=?",Long.class,content.get("id"),kind));
        if(!actual.equals(com.growthclub.publiccontent.PublicContentService.imageIds(doc)))throw ApiException.badRequest("invalid_public_backup",error);
      }
    }
  }
  private void validateQaRestored(){
    List<String> invalid=List.of(
      "SELECT COUNT(*) FROM gcw_questions q LEFT JOIN gcw_qa_rounds r ON r.id=q.round_id WHERE q.round_id IS NOT NULL AND r.id IS NULL",
      "SELECT COUNT(*) FROM gcw_qa_control c LEFT JOIN gcw_qa_rounds r ON r.id=c.current_round_id WHERE c.id<>1 OR (c.current_round_id IS NOT NULL AND r.id IS NULL)",
      "SELECT COUNT(*) FROM gcw_qa_materials m LEFT JOIN gcw_qa_rounds r ON r.id=m.round_id LEFT JOIN gcw_questions q ON q.id=m.question_id WHERE (m.round_id IS NOT NULL AND r.id IS NULL) OR (m.kind='answer' AND (q.id IS NULL OR NOT(m.round_id <=> q.round_id))) OR (m.kind<>'answer' AND (m.question_id IS NOT NULL OR m.round_id IS NULL))",
      "SELECT COUNT(*) FROM gcw_qa_feedback f LEFT JOIN gcw_questions q ON q.id=f.question_id WHERE q.id IS NULL OR f.user_id<>q.user_id",
      "SELECT COUNT(*) FROM gcw_qa_feed f LEFT JOIN gcw_questions q ON q.id=f.question_id LEFT JOIN gcw_posts p ON p.id=f.post_id WHERE q.id IS NULL OR p.id IS NULL",
      "SELECT COUNT(*) FROM gcw_qa_events e LEFT JOIN gcw_qa_rounds r ON r.id=e.round_id WHERE e.round_id IS NOT NULL AND r.id IS NULL",
      "SELECT COUNT(*) FROM (SELECT kind,round_id,question_id FROM gcw_qa_materials WHERE state='published' GROUP BY kind,round_id,question_id HAVING COUNT(*)>1) duplicates");
    if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_qa_control WHERE id=1",Long.class)!=1 || invalid.stream().anyMatch(sql->jdbc.queryForObject(sql,Long.class)>0))
      throw ApiException.badRequest("invalid_qa_backup","答疑备份关联不完整，恢复已回滚。");
  }
  private int tableCount(String table){try{Integer n=jdbc.queryForObject("SELECT COUNT(*) FROM "+table,Integer.class);return n==null?0:n;}catch(Exception e){return 0;}}
  private void insertBackupRow(String table,Map<String,Object> row){
    if(row.isEmpty())return;
    Map<String,Object> clean=new LinkedHashMap<>();
    for (var e: row.entrySet()) {
      if ("pending_openid".equals(e.getKey()) || "pending_phone_key".equals(e.getKey()) || "announcement_notify_key".equals(e.getKey()) || ("gcw_vod_assets".equals(table) && "active_source_key".equals(e.getKey()))) continue;
      clean.put(e.getKey(),e.getValue());
    }
    if(clean.isEmpty())return;
    String cols=String.join(",",clean.keySet().stream().map(c->"`"+c.replace("`","")+"`").toList());
    String marks=String.join(",",Collections.nCopies(clean.size(),"?"));
    Object[] args=clean.values().stream().map(v->v instanceof Map<?,?>||v instanceof List<?>?json.write(v):v).toArray();
    try { jdbc.update("INSERT INTO `"+table.replace("`","")+"`("+cols+") VALUES("+marks+")",args); }
    catch (Exception e) { throw new IllegalStateException("恢复数据失败: "+table,e); }
  }
  @SuppressWarnings("unchecked") private Map<String,Object> castMap(Map<?,?> m){Map<String,Object> o=new LinkedHashMap<>();for(var e:m.entrySet())o.put(String.valueOf(e.getKey()),e.getValue());return o;}

}
