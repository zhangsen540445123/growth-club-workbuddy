package com.growthclub.service;

import com.growthclub.common.*;
import com.growthclub.mapper.IdentityMapper;
import com.growthclub.security.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Statement;
import java.util.*;

@Service
public class MembershipApplicationService {
  private final JdbcTemplate jdbc;
  private final IdentityMapper identities;
  private final JwtService jwt;
  private final MemberService members;
  private final AuditService audit;
  private final NotificationService notifications;
  private static final String PROJECTION="id,display_name,reason,contact_hint,status,version,rejection_reason,closed_reason,created_at,updated_at,reviewed_at";

  public MembershipApplicationService(JdbcTemplate jdbc,IdentityMapper identities,JwtService jwt,
      MemberService members,AuditService audit,NotificationService notifications) {
    this.jdbc=jdbc;this.identities=identities;this.jwt=jwt;this.members=members;this.audit=audit;this.notifications=notifications;
  }

  private String pending(String token) {
    try {
      var principal=jwt.parse(token);
      if("wechat_pending".equals(principal.userType()))return principal.id();
    } catch(Exception ignored) {}
    throw ApiException.unauthorized("login_required","微信登录已过期，请重新登录。");
  }

  private Map<String,Object> lockIdentity(String openid) {
    identities.lockIdentityChanges();
    var identity=identities.lockWechatIdentity(openid);
    if(identity==null)throw ApiException.unauthorized("login_required","微信身份不存在，请重新登录。");
    return identity;
  }

  private String blocked(Map<String,Object> identity) {
    String user=Maps.text(identity.get("userId"));
    if(user.isBlank())return "";
    return identities.countActiveProfile(user)>0?"already_member":"membership_restricted";
  }

  public Map<String,Object> summary(String openid) {
    var rows=jdbc.queryForList("SELECT id,status,version,created_at,reviewed_at,rejection_reason,closed_reason FROM gcw_membership_applications WHERE openid=? ORDER BY id DESC LIMIT 1",openid);
    return rows.isEmpty()?Map.of():Maps.camelMap(rows.getFirst());
  }

  @Transactional(readOnly=true)
  public Map<String,Object> current(String token) {
    String openid=pending(token);var identity=identities.findWechatIdentity(openid);
    if(identity==null)throw ApiException.unauthorized("login_required","微信身份不存在，请重新登录。");
    String reason=blocked(identity);
    var history=Maps.camelList(jdbc.queryForList("SELECT "+PROJECTION+" FROM gcw_membership_applications WHERE openid=? ORDER BY id DESC LIMIT 20",openid));
    var latest=history.isEmpty()?Map.<String,Object>of():history.getFirst();
    return Maps.map("latest",latest,"history",history,"canApply",reason.isBlank()&&!"PENDING".equals(latest.get("status")),"blockedReason",reason);
  }

  @Transactional
  public Map<String,Object> submit(String token,Map<String,Object> input) {
    String openid=pending(token);
    String name=text(input.get("displayName"),30,true),reason=text(input.get("reason"),1000,true),contact=text(input.get("contactHint"),200,false);
    String key=text(input.get("requestKey"),100,true);
    var identity=lockIdentity(openid);
    String blocked=blocked(identity);
    if(!blocked.isBlank())throw ApiException.forbidden(blocked,"当前身份不能提交入会申请，请刷新会员状态或联系运营。");
    var duplicate=jdbc.queryForList("SELECT "+PROJECTION+" FROM gcw_membership_applications WHERE openid=? AND request_key=? FOR UPDATE",openid,key);
    if(!duplicate.isEmpty()){
      var previous=Maps.camelMap(duplicate.getFirst());
      if(!name.equals(previous.get("displayName"))||!reason.equals(previous.get("reason"))||!contact.equals(Maps.text(previous.get("contactHint"))))throw conflict("本次请求内容已变化，请刷新申请状态后重试。");
      return previous;
    }
    if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_membership_applications WHERE openid=? AND status='PENDING'",Integer.class,openid)>0)
      throw conflict("已有申请待审核，请勿重复提交。");
    var holder=new GeneratedKeyHolder();
    jdbc.update(con->{var ps=con.prepareStatement("INSERT INTO gcw_membership_applications(openid,display_name,reason,contact_hint,request_key) VALUES(?,?,?,?,?)",Statement.RETURN_GENERATED_KEYS);ps.setString(1,openid);ps.setString(2,name);ps.setString(3,reason);ps.setString(4,contact.isBlank()?null:contact);ps.setString(5,key);return ps;},holder);
    long id=Objects.requireNonNull(holder.getKey()).longValue();
    audit.logRequired(null,"微信申请人","submit_membership_application","gcw_membership_applications",String.valueOf(id),Map.of("status","PENDING"));
    return own(id,openid);
  }

  @Transactional
  public Map<String,Object> withdraw(String token,long id,long version) {
    String openid=pending(token);lockIdentity(openid);
    var row=own(id,openid);
    if("WITHDRAWN".equals(row.get("status")))return row;
    if(!"PENDING".equals(row.get("status"))||Maps.longValue(row.get("version"))!=version)throw conflict("申请状态已变化，请刷新后重试。");
    jdbc.update("UPDATE gcw_membership_applications SET status='WITHDRAWN',version=version+1 WHERE id=?",id);
    audit.logRequired(null,"微信申请人","withdraw_membership_application","gcw_membership_applications",String.valueOf(id),Map.of("status","WITHDRAWN"));
    return own(id,openid);
  }

  public void closeForPhone(String openid,String userId) {
    jdbc.update("UPDATE gcw_membership_applications SET status='CLOSED',closed_reason='PHONE_CLAIM',member_user_id=?,version=version+1,reviewed_at=NOW(3) WHERE openid=? AND status='PENDING'",userId,openid);
  }

  @Transactional(readOnly=true)
  public Map<String,Object> list(String status,String search,int page,int size) {
    members.requirePermission("manage_members");
    if(status!=null&&!status.isBlank()&&!List.of("PENDING","APPROVED","REJECTED","WITHDRAWN","CLOSED").contains(status))throw invalid();
    page=Math.max(1,page);size=Math.max(1,Math.min(100,size));
    String term=search==null?"":search.trim();
    String where=" WHERE (?='' OR status=?) AND (?='' OR display_name LIKE CONCAT('%',?,'%'))";
    String filter=status==null?"":status;
    long total=jdbc.queryForObject("SELECT COUNT(*) FROM gcw_membership_applications"+where,Long.class,filter,filter,term,term);
    var items=Maps.camelList(jdbc.queryForList("SELECT id,display_name,status,created_at,reviewed_at,version FROM gcw_membership_applications"+where+" ORDER BY id DESC LIMIT ? OFFSET ?",filter,filter,term,term,size,(page-1)*size));
    return Maps.map("items",items,"total",total,"page",page,"size",size,"pendingCount",jdbc.queryForObject("SELECT COUNT(*) FROM gcw_membership_applications WHERE status='PENDING'",Integer.class));
  }

  @Transactional(readOnly=true)
  public Map<String,Object> detail(long id) {
    members.requirePermission("manage_members");
    var row=find(id);
    var result=Maps.camelMap(row);result.remove("openid");result.remove("requestKey");result.remove("pendingOpenid");
    result.put("history",Maps.camelList(jdbc.queryForList("SELECT "+PROJECTION+" FROM gcw_membership_applications WHERE openid=? ORDER BY id DESC LIMIT 20",row.get("openid"))));
    return result;
  }

  @Transactional(readOnly=true)
  public List<Map<String,Object>> candidates(String search) {
    members.requirePermission("manage_members");members.requirePermission("manage_invites");
    String term=search==null?"":search.trim();
    return Maps.camelList(jdbc.queryForList("SELECT id,member_no,display_name,member_year,group_no,rights,contact FROM gcw_member_invites WHERE status='pending' AND role='member' AND bound_user_id IS NULL AND (?='' OR display_name LIKE CONCAT('%',?,'%') OR member_no LIKE CONCAT('%',?,'%')) ORDER BY id DESC LIMIT 50",term,term,term));
  }

  @Transactional
  public Map<String,Object> review(long id,Map<String,Object> input) {
    members.requirePermission("manage_members");
    String decision=Maps.text(input.get("decision"));
    if(!List.of("APPROVED","REJECTED").contains(decision))throw invalid();
    String rejection="REJECTED".equals(decision)?text(input.get("rejectionReason"),500,true):null;
    identities.lockIdentityChanges();
    if(!(input.get("version") instanceof Number))throw invalid();
    var locked=jdbc.queryForList("SELECT * FROM gcw_membership_applications WHERE id=? FOR UPDATE",id);
    if(locked.isEmpty())throw ApiException.notFound("not_found","申请不存在。");
    var row=locked.getFirst();long version=Maps.longValue(input.get("version"));
    if(!"PENDING".equals(row.get("status"))) {
      if(decision.equals(row.get("status"))&&SecurityUtils.current().id().equals(row.get("reviewer_id"))&&version+1==Maps.longValue(row.get("version"))&&("APPROVED".equals(decision)||Objects.equals(rejection,row.get("rejection_reason"))))return detail(id);
      throw conflict("申请已经处理，请刷新后查看结果。");
    }
    if(version!=Maps.longValue(row.get("version")))throw conflict("申请已更新，请刷新后审核。");
    String openid=Maps.text(row.get("openid"));
    var identity=identities.lockWechatIdentity(openid);
    if(identity==null)throw conflict("微信身份已变化，请重新核对。");
    if(!blocked(identity).isBlank())throw conflict("申请人会员身份已变化，请刷新后核对。");
    var actor=SecurityUtils.current();String uid=null;Long inviteId=null;
    if("APPROVED".equals(decision)) {
      uid=WechatUserIds.fromOpenid(openid);
      if(identities.countProfile(uid)>0)throw conflict("该身份已有会员档案，请人工核对。");
      int year=MembershipLabels.year(input.get("joinedYear"),MembershipLabels.calendarYear());
      Integer group=Maps.nullableInt(input.get("groupNo"));
      String rights=text(input.get("rights"),512,false),name=text(input.getOrDefault("displayName",row.get("display_name")),30,true);
      Map<String,Object> invite;
      if(input.get("inviteId")!=null) {
        members.requirePermission("manage_invites");inviteId=Maps.longValue(input.get("inviteId"));
        invite=identities.findInviteById(inviteId);
        if(invite==null||!"pending".equals(invite.get("status"))||!"member".equals(invite.get("role"))||!Maps.text(invite.get("boundUserId")).isBlank())throw conflict("该名册已被认领或不可关联，请重新选择。");
        name=Maps.text(invite.get("displayName"));year=Maps.integer(invite.get("memberYear"),year);group=Maps.nullableInt(invite.get("groupNo"));rights=Maps.text(invite.get("rights"));
      } else {
        var created=MemberInvites.create(identities,jdbc,name,"member",year,group,rights,null);
        inviteId=Maps.longValue(created.get("id"));invite=identities.findInviteById(inviteId);
      }
      if(group!=null&&jdbc.queryForObject("SELECT COUNT(*) FROM gcw_member_groups WHERE group_no=?",Integer.class,group)==0)throw invalid();
      identities.insertProfile(uid,Maps.text(invite.get("memberNo")),name,Maps.text(identity.get("avatarUrl")),"member",null,null,group,year,rights,null);
      jdbc.update("UPDATE gcw_profiles SET membership_method='MANUAL_REVIEW',membership_application_id=?,member_year=? WHERE user_id=?",id,MembershipLabels.calendarYear(),uid);
      if(identities.bindInvite(inviteId,uid)!=1)throw conflict("名册状态已变化，请重试。");
      identities.bindWechatIdentity(openid,uid);
      notifications.send(uid,"会员申请已通过","欢迎加入成长会，你已可以使用会员功能。","identity","member",Maps.text(invite.get("memberNo")));
    }
    jdbc.update("UPDATE gcw_membership_applications SET status=?,version=version+1,reviewer_id=?,reviewer_name=?,rejection_reason=?,member_user_id=?,invite_id=?,reviewed_at=NOW(3) WHERE id=?",decision,actor.id(),actor.displayName(),rejection,uid,inviteId,id);
    audit.logRequired(actor.id(),actor.displayName(),"review_membership_application","gcw_membership_applications",String.valueOf(id),Maps.map("status",decision,"memberUserId",uid,"inviteId",inviteId));
    return detail(id);
  }

  private Map<String,Object> own(long id,String openid) {
    var rows=jdbc.queryForList("SELECT "+PROJECTION+" FROM gcw_membership_applications WHERE id=? AND openid=?",id,openid);
    if(rows.isEmpty())throw ApiException.notFound("not_found","申请不存在。");return Maps.camelMap(rows.getFirst());
  }
  private Map<String,Object> find(long id) {
    var rows=jdbc.queryForList("SELECT * FROM gcw_membership_applications WHERE id=?",id);
    if(rows.isEmpty())throw ApiException.notFound("not_found","申请不存在。");return rows.getFirst();
  }
  private static String text(Object raw,int max,boolean required) {
    String value=Maps.text(raw).trim();
    if(required&&value.isEmpty()||value.codePointCount(0,value.length())>max)throw invalid();return value;
  }
  private static ApiException invalid(){return ApiException.badRequest("invalid_input","请检查必填内容和字数限制。");}
  private static ApiException conflict(String message){return new ApiException(409,"application_conflict",message);}
}
