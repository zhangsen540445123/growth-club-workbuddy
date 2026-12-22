package com.growthclub.common;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

public final class MembershipLabels {
  private MembershipLabels() {}
  public static int calendarYear(){return LocalDate.now(ZoneId.of("Asia/Shanghai")).getYear();}
  public static int year(Object value,int fallback){
    if(value==null||String.valueOf(value).isBlank())return fallback;
    Integer year=Maps.nullableInt(value);
    if(year==null||year<2000||year>2100)throw ApiException.badRequest("invalid_member_year","年度标签应为2000至2100之间的年份。");
    return year;
  }
  public static Map<String,Object> tier(Object joinedYear){return tier(joinedYear,calendarYear());}
  public static Map<String,Object> tier(Object joinedYear,int currentYear){
    int joined=Maps.integer(joinedYear,currentYear),years=Math.max(1,currentYear-joined+1);
    String key=joined==2020?"founder":years>=8?"honor":years>=6?"iron":years>=2?"returning":"new";
    String label=switch(key){case "founder"->"创始会员";case "honor"->"荣誉会员";case "iron"->"铁杆会员";case "returning"->"老会员";default->"萌新会员";};
    return Maps.map("years",years,"key",key,"label",label,"ornament","");
  }
  public static String roleLabel(String role){return switch(role){case "admin"->"管理员";case "operator"->"运营";case "assistant"->"助教";default->"会员";};}
  public static String displayTag(Map<String,Object> profile){
    if(profile==null||profile.isEmpty())return "成长会会员";
    String role=Maps.keep(profile.get("role"),"member");
    if("member".equals(role))return String.valueOf(tier(profile.get("joinedYear")).get("label"));
    String tag=Maps.text(profile.get("customTag")).trim();
    return tag.isEmpty()?roleLabel(role):tag.substring(0,tag.offsetByCodePoints(0,Math.min(24,tag.codePointCount(0,tag.length()))));
  }
  public static String customTag(Object value){
    String tag=Maps.text(value).trim();
    if(tag.codePointCount(0,tag.length())>24)throw ApiException.badRequest("invalid_custom_tag","对外标签最多24个字。");
    return tag.isEmpty()?null:tag;
  }
  public static void enrich(Map<String,Object> profile){
    profile.put("memberTier",tier(profile.get("joinedYear")));
    profile.put("displayTag",displayTag(profile));
    profile.put("canSetTag",!"member".equals(Maps.keep(profile.get("role"),"member")));
  }
}
