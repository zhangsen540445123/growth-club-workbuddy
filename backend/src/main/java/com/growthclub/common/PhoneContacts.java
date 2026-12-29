package com.growthclub.common;

import com.growthclub.mapper.IdentityMapper;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class PhoneContacts {
  private PhoneContacts() {}

  public static String normalize(Object value) {
    String phone=Maps.text(value).replaceAll("[\\s\\p{Z}-]+","");
    if(phone.startsWith("+86"))phone=phone.substring(3);
    else if(phone.startsWith("0086"))phone=phone.substring(4);
    else if(phone.length()==13&&phone.startsWith("86"))phone=phone.substring(2);
    return phone;
  }
  public static String validate(Object value,boolean required) {
    String phone=normalize(value);
    if((required||!phone.isEmpty())&&!phone.matches("^1[0-9]{10}$"))
      throw ApiException.badRequest("invalid_contact_phone",ErrorMessages.of("invalid_contact_phone"));
    return phone;
  }

  // Call inside the writing transaction. Locking reads bypass repeatable-read snapshots.
  public static Registry lock(IdentityMapper mapper) {
    if(mapper.lockIdentityChanges()==null)throw new IllegalStateException("Identity guard is missing");
    return new Registry(mapper.lockProfileContacts(),mapper.lockInviteContacts());
  }
  public record Registry(List<Map<String,Object>> profiles,List<Map<String,Object>> invites) {
    public Map<String,Object> owner(String phone,String excludeUser,Long excludeInvite) {
      if(phone.isEmpty())return null;
      for(var p:profiles)if(phone.equals(normalize(p.get("contact")))&&!Objects.equals(excludeUser,p.get("userId")))return p;
      for(var p:invites) {
        if(excludeInvite!=null&&excludeInvite.equals(Maps.longValue(p.get("id"))))continue;
        // Deactivation revokes the roster entry but preserves its original owner.
        if(excludeUser!=null&&excludeUser.equals(p.get("boundUserId"))&&
            ("bound".equals(p.get("status"))||"revoked".equals(p.get("status"))))continue;
        if(phone.equals(normalize(p.get("contact"))))return p;
      }
      return null;
    }
    public Map<String,Object> pending(String phone) {
      return invites.stream().filter(p->"pending".equals(p.get("status"))&&phone.equals(normalize(p.get("contact")))).findFirst().orElse(null);
    }
    public void requireAvailable(String phone,String excludeUser,Long excludeInvite) {
      if(owner(phone,excludeUser,excludeInvite)!=null)
        throw ApiException.badRequest("duplicate_contact_phone","该手机号已登记，一个手机号只能对应一个身份。");
    }
  }
}
