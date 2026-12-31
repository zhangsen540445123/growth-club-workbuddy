package com.growthclub.service;

import com.growthclub.common.*;
import com.growthclub.mapper.IdentityMapper;
import com.growthclub.security.SecurityUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class MemberIdentityMigrationService {
  private final IdentityMapper identities;
  private final JdbcTemplate jdbc;
  private final AuditService audit;
  private final NotificationService notifications;
  private static final List<String> OWNED_TABLES=List.of(
    "gcw_activity_log","gcw_answers","gcw_badge_boxes","gcw_course_view_events","gcw_course_views",
    "gcw_growth_feedback","gcw_learning_progress","gcw_notifications","gcw_points_ledger",
    "gcw_post_bookmarks","gcw_post_comments","gcw_post_likes","gcw_posts","gcw_questions",
    "gcw_user_badges","gcw_weekly_reviews","gcw_user_prefs","gcw_qa_feedback");
  private static final Map<String,String> REFERENCES=Map.of(
    "gcw_posts","feedback_by","gcw_growth_feedback","author_id","gcw_announcements","created_by",
    "gcw_courses","created_by","gcw_member_groups","assistant_user_id","gcw_member_invites","bound_user_id",
    "gcw_app_config","updated_by","sys_admin_users","linked_profile_user_id","gcw_files","owner_user_id");
  public MemberIdentityMigrationService(IdentityMapper identities,JdbcTemplate jdbc,AuditService audit,NotificationService notifications){
    this.identities=identities;this.jdbc=jdbc;this.audit=audit;this.notifications=notifications;
  }

  @Transactional
  public Map<String,Object> migrate(String oldPhone,String newPhone){
    var actor=SecurityUtils.current();
    if(!"admin".equals(actor.role()))throw ApiException.forbidden("migrate_admin_only","只有管理员可以执行换号迁移。");
    String from=PhoneContacts.validate(oldPhone,true),to=PhoneContacts.validate(newPhone,true);
    if(from.equals(to))throw ApiException.badRequest("same_contact_phone","新旧手机号不能相同。");
    jdbc.queryForList("SELECT id FROM gcw_qa_control WHERE id=1 FOR UPDATE");
    var registry=PhoneContacts.lock(identities);
    var owners=registry.profiles().stream().filter(row->from.equals(PhoneContacts.normalize(row.get("contact")))).toList();
    if(owners.isEmpty())throw ApiException.notFound("old_contact_not_found","找不到旧手机号对应的会员。");
    if(owners.size()!=1)throw ApiException.badRequest("duplicate_contact_phone","旧手机号存在多条历史身份，请先人工核对。");
    String oldUid=Maps.text(owners.getFirst().get("userId"));
    var verified=jdbc.queryForList("SELECT openid FROM gcw_verified_phone_identities WHERE phone=? FOR UPDATE",to);
    if(verified.isEmpty())return Maps.map("ok",false,"reason","new_phone_not_signed_in","contact",to);
    String openid=Maps.text(verified.getFirst().get("openid")),newUid=WechatUserIds.fromOpenid(openid);
    if(oldUid.equals(newUid))throw ApiException.badRequest("same_identity","两个手机号对应同一个微信身份，请由本人在小程序资料中更新手机号。");
    var targetWechat=identities.lockWechatIdentity(openid);
    if(targetWechat==null||!Maps.text(targetWechat.get("userId")).isBlank()||identities.findProfileByUserId(newUid)!=null)
      throw ApiException.badRequest("new_uid_has_profile","新微信身份已绑定会员，不能覆盖已有身份。");
    registry.requireAvailable(to,oldUid,null);
    // Never purge target data: an unexpected owner must be reviewed before migration.
    for(String table:OWNED_TABLES)assertEmpty(table,"user_id",newUid);
    for(var entry:REFERENCES.entrySet())assertEmpty(entry.getKey(),entry.getValue(),newUid);
    if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_announcements WHERE audience='member' AND audience_ref=?",Integer.class,newUid)>0)
      throw ApiException.badRequest("new_identity_has_data","新身份已有定向公告，不能自动覆盖或合并。");
    Map<String,Object> source=identities.findProfileByUserId(oldUid),moved=new LinkedHashMap<>();
    for(var invite:registry.invites())if(oldUid.equals(invite.get("boundUserId"))&&from.equals(PhoneContacts.normalize(invite.get("contact"))))
      jdbc.update("UPDATE gcw_member_invites SET contact=? WHERE id=?",to,invite.get("id"));
    for(String table:OWNED_TABLES)move(table,"user_id",oldUid,newUid,moved);
    for(var entry:REFERENCES.entrySet())move(entry.getKey(),entry.getValue(),oldUid,newUid,moved);
    move("gcw_qa_events","target_user_id",oldUid,newUid,moved);
    move("gcw_membership_applications","member_user_id",oldUid,newUid,moved);
    int audiences=jdbc.update("UPDATE gcw_announcements SET audience_ref=? WHERE audience='member' AND audience_ref=?",newUid,oldUid);
    if(audiences>0)moved.put("gcw_announcements.audience_ref",audiences);
    jdbc.update("UPDATE gcw_wechat_identities SET user_id=NULL,updated_at=NOW(3) WHERE user_id=?",oldUid);
    if(identities.bindWechatIdentity(openid,newUid)!=1)throw new IllegalStateException("Verified WeChat identity disappeared");
    if(jdbc.update("UPDATE gcw_profiles SET user_id=?,contact=?,updated_at=NOW(3) WHERE user_id=?",newUid,to,oldUid)!=1)
      throw new IllegalStateException("Source member disappeared");
    var detail=Maps.map("old_uid",oldUid,"new_uid",newUid,"old_contact",from,"new_contact",to,"moved",moved,"purged",0,"member_no",source.get("memberNo"));
    audit.logRequired(actor.id(),actor.displayName(),"migrate_contact","gcw_profiles",newUid,detail);
    notifications.send(newUid,"登录手机号已更新","你的历史动态、作业、勋章与复盘已保留，请用新手机号登录。","identity","member",Maps.text(source.get("memberNo")));
    return Maps.map("ok",true,"old_uid",oldUid,"new_uid",newUid,"contact",to,"name",source.get("displayName"),"member_no",source.get("memberNo"),"moved",moved,"purged",0);
  }
  private void assertEmpty(String table,String column,String uid){
    if(jdbc.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE "+column+"=?",Integer.class,uid)>0)
      throw ApiException.badRequest("new_identity_has_data","新身份已有业务记录，不能自动覆盖或合并。");
  }
  private void move(String table,String column,String from,String to,Map<String,Object> moved){
    int rows=jdbc.update("UPDATE "+table+" SET "+column+"=? WHERE "+column+"=?",to,from);
    if(rows>0)moved.put(table+"."+column,rows);
  }
}
