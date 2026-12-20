package com.growthclub.security;

import com.growthclub.mapper.AdminMapper;
import com.growthclub.mapper.IdentityMapper;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Map;

@Service
public class CurrentIdentityResolver {
  private final AdminMapper admins;
  private final IdentityMapper profiles;
  public CurrentIdentityResolver(AdminMapper admins,IdentityMapper profiles) { this.admins=admins; this.profiles=profiles; }
  public static boolean staff(String role) { return List.of("admin","operator","assistant").contains(role); }
  public AuthPrincipal resolve(AuthPrincipal principal) {
    Map<String,Object> row;
    if(principal.isAdminAccount()) {
      row=admins.findById(Long.parseLong(principal.id()));
      if(row==null||!"active".equals(row.get("status")))return null;
      Object linked=row.get("linkedProfileUserId");
      if(linked!=null&&!linked.toString().isBlank()) {
        row=profiles.findProfileByUserId(linked.toString());
        if(row==null||profiles.countActiveProfile(linked.toString())==0)return null;
      }
      if(!staff(String.valueOf(row.get("role"))))return null;
    } else if(principal.isMemberAccount()) {
      row=profiles.findProfileByUserId(principal.id());
      if(row==null||profiles.countActiveProfile(principal.id())==0)return null;
    } else return null;
    return new AuthPrincipal(principal.id(),principal.userType(),String.valueOf(row.get("role")),String.valueOf(row.get("displayName")));
  }
}
