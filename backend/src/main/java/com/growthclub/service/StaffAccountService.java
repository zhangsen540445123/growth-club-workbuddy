package com.growthclub.service;

import com.growthclub.common.*;
import com.growthclub.mapper.AdminMapper;
import com.growthclub.mapper.IdentityMapper;
import com.growthclub.security.CurrentIdentityResolver;
import com.growthclub.security.SecurityUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class StaffAccountService {
  private final AdminMapper admins;
  private final IdentityMapper profiles;
  private final MemberService member;
  private final JdbcTemplate jdbc;
  private final PasswordEncoder passwords;
  private final AuditService audit;
  public StaffAccountService(AdminMapper admins,IdentityMapper profiles,MemberService member,JdbcTemplate jdbc,PasswordEncoder passwords,AuditService audit) {
    this.admins=admins;this.profiles=profiles;this.member=member;this.jdbc=jdbc;this.passwords=passwords;this.audit=audit;
  }
  public List<Map<String,Object>> list() {
    member.requirePermission("manage_roles");
    List<Map<String,Object>> result=new ArrayList<>();
    for(var account:admins.list()) {
      Map<String,Object> row=new LinkedHashMap<>(account);
      String uid=Maps.text(row.get("linkedProfileUserId"));
      if(!uid.isBlank()) {
        var profile=profiles.findProfileByUserId(uid);
        row.put("role",profile==null?"member":profile.get("role"));
        row.put("displayName",profile==null?row.get("displayName"):profile.get("displayName"));
        row.put("profileActive",profile!=null&&profiles.countActiveProfile(uid)>0&&CurrentIdentityResolver.staff(Maps.text(profile.get("role"))));
      } else row.put("profileActive",true);
      result.add(row);
    }
    return result;
  }
  @Transactional public Map<String,Object> save(Map<String,Object> input) {
    member.requirePermission("manage_roles");
    Long id=input.get("id")==null?null:Maps.longValue(input.get("id"));
    var current=id==null?null:admins.findById(id);
    if(id!=null&&(current==null||Maps.text(current.get("linkedProfileUserId")).isBlank()))
      throw ApiException.badRequest("invalid_input","此入口仅管理关联名册的员工账号。");
    String uid=id==null?Maps.text(input.get("linkedProfileUserId")):Maps.text(current.get("linkedProfileUserId"));
    var locked=jdbc.queryForList("SELECT user_id FROM gcw_profiles WHERE user_id=? FOR UPDATE",uid);
    var profile=locked.isEmpty()?null:profiles.findProfileByUserId(uid);
    if(profile==null||!CurrentIdentityResolver.staff(Maps.text(profile.get("role"))))
      throw ApiException.badRequest("invalid_input","请先在会员名册中设置员工角色。");
    String status=Maps.text(input.get("status"));
    if(!List.of("active","paused").contains(status))throw ApiException.badRequest("invalid_input","请选择账号状态。");
    if(id!=null&&String.valueOf(id).equals(SecurityUtils.current().id())&&SecurityUtils.current().isAdminAccount()&&!"active".equals(status))
      throw ApiException.badRequest("invalid_input","不能停用当前登录账号。");
    String username=id==null?Maps.text(input.get("username")).trim():Maps.text(current.get("username"));
    String password=Maps.text(input.get("password"));
    if(!username.matches("[A-Za-z0-9_.-]{3,64}")||((id==null||!password.isEmpty())&&(password.length()<10||password.length()>72)))
      throw ApiException.badRequest("invalid_input","用户名需为 3 至 64 位字母、数字或 ._-；密码需为 10 至 72 位。");
    if(id==null&&(!jdbc.queryForList("SELECT id FROM sys_admin_users WHERE linked_profile_user_id=?",uid).isEmpty()||admins.countByUsername(username)>0))
      throw ApiException.badRequest("invalid_input","该员工或用户名已有后台账号。");
    String hash=password.isEmpty()?null:passwords.encode(password);
    if(id==null)jdbc.update("INSERT INTO sys_admin_users(username,password_hash,display_name,role,status,linked_profile_user_id) VALUES(?,?,?,?,?,?)",username,hash,profile.get("displayName"),profile.get("role"),status,uid);
    else admins.update(Maps.map("id",id,"displayName",profile.get("displayName"),"role",profile.get("role"),"status",status,"linkedProfileUserId",uid,"passwordHash",hash));
    var actor=SecurityUtils.current();
    audit.log(actor.id(),actor.displayName(),"save_staff_account","sys_admin_users",username,Maps.map("linkedProfileUserId",uid,"status",status));
    return Maps.map("ok",true);
  }
}
