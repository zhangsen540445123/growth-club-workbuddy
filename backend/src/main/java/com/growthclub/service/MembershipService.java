package com.growthclub.service;

import com.growthclub.common.Maps;
import com.growthclub.common.MembershipLabels;
import com.growthclub.mapper.IdentityMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;

@Service
public class MembershipService {
  private final IdentityMapper profiles;
  private final AuditService audit;
  public MembershipService(IdentityMapper profiles,AuditService audit){this.profiles=profiles;this.audit=audit;}

  @Transactional
  public void rollAll(String actorId,String actorName){
    int year=MembershipLabels.calendarYear(),rows=profiles.rollAllMembershipYears(year);
    if(rows>0)audit.log(actorId,actorName,"roll_member_year","gcw_profiles",String.valueOf(year),Maps.map("rows",rows,"year",year));
  }

  @Transactional
  public void rollYear(String userId){
    int year=MembershipLabels.calendarYear();
    Map<String,Object> before=profiles.findProfileByUserId(userId);
    if(before==null||!"member".equals(before.get("role"))||!"active".equals(before.get("status"))||Maps.integer(before.get("memberYear"),0)==year)return;
    if(profiles.rollMembershipYear(userId,year)>0)
      audit.log(userId,Maps.text(before.get("displayName")),"roll_member_year","gcw_profiles",userId,Maps.map("from",before.get("memberYear"),"to",year,"joined_year",before.get("joinedYear")));
  }
}
