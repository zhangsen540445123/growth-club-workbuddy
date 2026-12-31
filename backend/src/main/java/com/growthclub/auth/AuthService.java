package com.growthclub.auth;

import com.growthclub.common.ApiException;
import com.growthclub.common.JsonSupport;
import com.growthclub.common.Maps;
import com.growthclub.common.PhoneContacts;
import com.growthclub.common.WechatUserIds;
import com.growthclub.mapper.AdminMapper;
import com.growthclub.mapper.IdentityMapper;
import com.growthclub.security.AuthPrincipal;
import com.growthclub.security.JwtService;
import com.growthclub.security.CurrentIdentityResolver;
import com.growthclub.service.NotificationService;
import com.growthclub.service.MembershipService;
import com.growthclub.service.VerifiedPhoneService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class AuthService {
  private final WeChatClient wechatClient;
  private final IdentityMapper identityMapper;
  private final AdminMapper adminMapper;
  private final JwtService jwtService;
  private final PasswordEncoder passwordEncoder;
  private final NotificationService notificationService;
  private final JsonSupport json;
  private final CurrentIdentityResolver identities;
  private final MembershipService membership;
  private final VerifiedPhoneService verifiedPhones;
  @org.springframework.beans.factory.annotation.Autowired private com.growthclub.service.MembershipApplicationService applications;

  public AuthService(WeChatClient wechatClient, IdentityMapper identityMapper, AdminMapper adminMapper,
                     JwtService jwtService, PasswordEncoder passwordEncoder,
                     NotificationService notificationService, JsonSupport json,CurrentIdentityResolver identities,MembershipService membership,VerifiedPhoneService verifiedPhones) {
    this.wechatClient = wechatClient; this.identityMapper = identityMapper; this.adminMapper = adminMapper;
    this.jwtService = jwtService; this.passwordEncoder = passwordEncoder;
    this.notificationService = notificationService; this.json = json;
    this.identities=identities;
    this.membership=membership;
    this.verifiedPhones=verifiedPhones;
  }

  @Transactional
  public Map<String,Object> wechatLogin(String code, String nickName, String avatarUrl) {
    WeChatClient.Session session = wechatClient.exchangeCode(code);
    String openid = session.openid();
    membership.rollAll(null,"系统");
    String nickname = clean(nickName, 128);
    String avatar = clean(avatarUrl, 1024);
    identityMapper.upsertWechatIdentity(openid, session.unionid(), nickname, avatar);
    Map<String,Object> identity = identityMapper.findWechatIdentity(openid);
    String userId = identity == null ? null : value(identity.get("userId"));
    if (userId != null) {
      if (avatar != null) identityMapper.updateProfileAvatarIfEmpty(userId, avatar);
      if(identities.resolve(new AuthPrincipal(userId,"member","member",""))!=null)return buildBoundLogin(userId, openid);
    }
    return pendingLogin(openid,identity);
  }

  private Map<String,Object> pendingLogin(String openid,Map<String,Object> identity) {
    if(identity==null)identity=Map.of();
    String pending = jwtService.issue(new AuthPrincipal(openid, "wechat_pending", "pending", "微信用户"));
    // A historical member link is not evidence of WeChat phone authorization.
    boolean verified=identityMapper.countVerifiedPhone(openid)>0;
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("requiresPhone", true);
    out.put("phoneVerified", verified);
    out.put("memberVerified", false);
    out.put("memberReason",value(identity.get("userId"))!=null?"membership_restricted":verified?"not_registered":"phone_required");
    out.put("pendingToken", pending);
    out.put("openid", openid);
    if(applications!=null)out.put("membershipApplication",applications.summary(openid));
    if (value(identity.get("nickname")) != null) out.put("nickName", identity.get("nickname"));
    if (value(identity.get("avatarUrl")) != null) out.put("avatarUrl", identity.get("avatarUrl"));
    return out;
  }

  @Transactional(readOnly=true)
  public Map<String,Object> wechatStatus(String pendingToken) {
    AuthPrincipal pending=parsePending(pendingToken);
    var identity=identityMapper.findWechatIdentity(pending.id());
    if(identity==null)throw ApiException.unauthorized("login_required","微信登录已过期，请重新登录。");
    boolean phone=identityMapper.countVerifiedPhone(pending.id())>0;
    String userId=value(identity.get("userId"));
    boolean member=userId!=null&&identityMapper.countActiveProfile(userId)>0;
    return Maps.map("phoneVerified",phone,"memberVerified",member,
      "membershipApplication",applications==null?Map.of():applications.summary(pending.id()),
      "memberReason",member?"":userId!=null?"membership_restricted":phone?"not_registered":"phone_required");
  }

  private AuthPrincipal parsePending(String token) {
    try {var p=jwtService.parse(token);if("wechat_pending".equals(p.userType()))return p;}
    catch(Exception ignored){}
    throw ApiException.unauthorized("login_required","微信登录已过期，请重新登录。");
  }

  @Transactional
  public Map<String,Object> bindPhone(String pendingToken, String phoneCode) {
    AuthPrincipal pending;
    try { pending = jwtService.parse(pendingToken); }
    catch (Exception e) { throw ApiException.unauthorized("invalid_input", "微信登录已过期，请重新登录。"); }
    if (!"wechat_pending".equals(pending.userType())) throw ApiException.unauthorized("invalid_input", "微信登录状态无效，请重新登录。");
    String openid = pending.id();
    Map<String,Object> identity = identityMapper.findWechatIdentity(openid);
    if (identity == null) throw ApiException.unauthorized("invalid_input", "微信身份不存在，请重新登录。");
    String avatar = value(identity.get("avatarUrl"));
    String boundUserId = value(identity.get("userId"));
    if (boundUserId != null) {
      if (avatar != null) identityMapper.updateProfileAvatarIfEmpty(boundUserId, avatar);
      return buildBoundLogin(boundUserId, openid);
    }
    String phone = PhoneContacts.validate(wechatClient.getPhoneNumber(phoneCode),true);
    verifiedPhones.remember(openid,phone);
    var registry=PhoneContacts.lock(identityMapper);
    identity=identityMapper.lockWechatIdentity(openid);
    if(value(identity.get("userId"))!=null)return buildBoundLogin(value(identity.get("userId")),openid);
    Map<String,Object> candidate=registry.pending(phone);
    if(candidate==null)throw ApiException.badRequest("not_registered","找不到用户信息，请联系运营确认手机号是否已导入名册。");
    registry.requireAvailable(phone,null,Maps.longValue(candidate.get("id")));
    Map<String,Object> invite=identityMapper.findInviteById(Maps.longValue(candidate.get("id")));
    LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
    String userId = WechatUserIds.fromOpenid(openid);
    long inviteId = ((Number)invite.get("id")).longValue();
    String memberNo = invite.get("memberNo") == null ? String.format("GCW-%d-%04d", LocalDate.now().getYear(), inviteId) : String.valueOf(invite.get("memberNo"));
    Integer groupNo = invite.get("groupNo") == null ? null : ((Number)invite.get("groupNo")).intValue();
    int memberYear=Maps.integer(invite.get("memberYear"),today.getYear());
    identityMapper.insertProfile(userId, memberNo, String.valueOf(invite.get("displayName")), avatar,
      String.valueOf(invite.get("role")), null, null, groupNo, memberYear,
      invite.get("rights") == null ? null : String.valueOf(invite.get("rights")), phone);
    if(invite.get("customTag")!=null)identityMapper.updateCustomTag(userId,String.valueOf(invite.get("customTag")));
    if(identityMapper.bindInvite(inviteId, userId)!=1)throw ApiException.badRequest("contact_mismatch","名册状态已变化，请重新登录。");
    identityMapper.bindWechatIdentity(openid, userId);
    if(applications!=null)applications.closeForPhone(openid,userId);
    notificationService.send(userId, "已识别你的会员身份", "欢迎加入成长会，会员编号 " + memberNo, "identity", "member", memberNo);
    return buildBoundLogin(userId, openid);
  }

  @Transactional
  public Map<String,Object> adminLogin(String username, String password) {
    Map<String,Object> row = adminMapper.findByUsername(username == null ? "" : username.trim());
    if (row == null || !"active".equals(String.valueOf(row.get("status")))) {
      throw ApiException.unauthorized("login_failed", "用户名或密码错误。");
    }
    if (!passwordEncoder.matches(password == null ? "" : password, String.valueOf(row.get("passwordHash")))) {
      throw ApiException.unauthorized("login_failed", "用户名或密码错误。");
    }
    long id = ((Number)row.get("id")).longValue();
    adminMapper.touchLogin(id);
    AuthPrincipal principal = new AuthPrincipal(String.valueOf(id), "admin", String.valueOf(row.get("role")), String.valueOf(row.get("displayName")));
    principal=identities.resolve(principal);
    if(principal==null)throw ApiException.unauthorized("login_failed","账号已停用或不具备后台身份。");
    membership.rollAll(principal.id(),principal.displayName());
    String token = jwtService.issue(principal);
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("token", token);
    out.put("tokenType", "Bearer");
    out.put("admin", Map.of("id", id, "username", row.get("username"), "displayName", principal.displayName(), "role", principal.role()));
    return out;
  }

  public Map<String,Object> currentIdentity() {
    AuthPrincipal p = com.growthclub.security.SecurityUtils.current();
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("id", p.id()); out.put("userType", p.userType()); out.put("role", p.role()); out.put("displayName", p.displayName());
    if (p.isMemberAccount()) {
      Map<String,Object> profile = identityMapper.findProfileByUserId(p.id());
      out.put("profile", profile);
    }
    return out;
  }

  private Map<String,Object> buildBoundLogin(String userId, String openid) {
    if(identities.resolve(new AuthPrincipal(userId,"member","member",""))==null)
      throw ApiException.forbidden("membership_required","账号已停用，请联系运营。");
    Map<String,Object> profile = identityMapper.findProfileByUserId(userId);
    if (profile == null) throw ApiException.forbidden("membership_required", "找不到用户信息，请联系运营确认手机号是否已导入名册。");
    String status = String.valueOf(profile.get("status"));
    if (!"active".equals(status) || identityMapper.countActiveProfile(userId) == 0) {
      throw ApiException.forbidden("membership_required", "账号已停用，请联系运营。");
    }
    String role = String.valueOf(profile.get("role"));
    String name = String.valueOf(profile.get("displayName"));
    String token = jwtService.issue(new AuthPrincipal(userId, "member", role, name));
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("token", token);
    out.put("tokenType", "Bearer");
    out.put("requiresPhone", false);
    out.put("phoneVerified", identityMapper.countVerifiedPhoneForUser(userId)>0);
    out.put("memberVerified", true);
    out.put("membershipMethod",profile.get("membershipMethod"));
    out.put("openid", openid);
    out.put("profile", profile);
    return out;
  }

  private static String value(Object raw) {
    if (raw == null) return null;
    String s = String.valueOf(raw).trim();
    return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : s;
  }

  private static String clean(String raw, int maxLength) {
    String s = value(raw);
    if (s == null) return null;
    return s.length() > maxLength ? s.substring(0, maxLength) : s;
  }

}
