package com.growthclub.common;

import com.growthclub.mapper.IdentityMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.Map;
import java.util.UUID;

public final class MemberInvites {
  private MemberInvites() {}

  public static Map<String,Object> create(IdentityMapper identities, JdbcTemplate jdbc, String name,
      String role, int year, Integer group, String rights, String contact) {
    String code="GCW-"+UUID.randomUUID().toString().replace("-","").substring(0,8).toUpperCase();
    var row=Maps.map("code",code,"memberNo","TMP-"+UUID.randomUUID(),"displayName",name,
      "role",role,"groupNo",group,"rights",rights,"validFrom",null,"validUntil",null,
      "contact",contact,"memberYear",year,"customTag",null);
    identities.insertInvite(row);
    String number=String.format("GCW-%d-%04d",MembershipLabels.calendarYear(),Maps.longValue(row.get("id")));
    jdbc.update("UPDATE gcw_member_invites SET member_no=? WHERE id=?",number,row.get("id"));
    return Maps.map("code",code,"member_no",number,"id",row.get("id"));
  }
}
