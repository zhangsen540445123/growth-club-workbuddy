package com.growthclub.annualgoals;

import com.fasterxml.jackson.databind.JsonNode;
import com.growthclub.common.JsonSupport;
import com.growthclub.common.Maps;
import com.growthclub.common.PhoneContacts;
import com.growthclub.mapper.IdentityMapper;
import com.growthclub.service.MemberService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class AnnualGoalsService {
  public static final List<String> KEYS=List.of("study","experience","relax","family","core","work","social","finance","health");
  public static final List<String> LABELS=List.of("学习成长","体验突破","休闲娱乐","家庭生活","生命状态","工作事业","人际社群","财务理财","健康身体");
  private final MemberService member;
  private final IdentityMapper profiles;
  private final JsonSupport json;
  private final TimeManagerClient client;

  public AnnualGoalsService(MemberService member,IdentityMapper profiles,JsonSupport json,TimeManagerClient client){this.member=member;this.profiles=profiles;this.json=json;this.client=client;}

  public Map<String,Object> get(){
    member.requireActiveMember();
    int year=AnnualGoalArchives.currentYear();
    Map<String,Object> profile=profiles.findProfileByUserId(member.currentUserId());
    List<String> local=AnnualGoalArchives.local(profile.get("archive"),year,json);
    String phone=PhoneContacts.normalize(profile.get("contact"));
    var remote=phone.matches("1[0-9]{10}")?client.query(phone,year):new TimeManagerClient.Result("no_phone",null);
    List<Map<String,Object>> cells=new ArrayList<>();
    for(int i=0;i<9;i++){
      String key=KEYS.get(i),text=local.get(i);
      List<JsonNode> goals=new ArrayList<>();
      if(remote.categories()!=null&&remote.categories().path(key).isArray())remote.categories().path(key).forEach(goals::add);
      goals.sort(AnnualGoalsService::compareGoals);
      boolean hasLocal=!text.isBlank();
      cells.add(Maps.map("key",key,"label",LABELS.get(i),"source",hasLocal?"local":goals.isEmpty()?"empty":"time_manager",
          "text",hasLocal?text:"","goals",hasLocal?List.of():goals));
    }
    return Maps.map("year",year,"localGoals",local,"cells",cells,"remoteStatus",remote.status());
  }
  static int compareGoals(JsonNode a,JsonNode b){
    boolean ac=a.path("completed").asBoolean(),bc=b.path("completed").asBoolean();
    if(ac!=bc)return ac?1:-1;
    if(!ac){
      int frog=Boolean.compare(b.path("isFrogGoal").asBoolean(),a.path("isFrogGoal").asBoolean());
      if(frog!=0)return frog;
      if(a.path("sortOrder").isNumber()&&b.path("sortOrder").isNumber()){
        int order=Integer.compare(a.path("sortOrder").asInt(),b.path("sortOrder").asInt());if(order!=0)return order;
      }
      else if(a.path("sortOrder").isNumber()!=b.path("sortOrder").isNumber())return a.path("sortOrder").isNumber()?-1:1;
    }
    String at=ac?time(a,"completedAt"):time(a,"createdAt"),bt=ac?time(b,"completedAt"):time(b,"createdAt");
    int date=bt.compareTo(at);
    return date!=0?date:b.path("id").asText().compareTo(a.path("id").asText());
  }
  private static String time(JsonNode goal,String key){String value=goal.path(key).asText("");return value.isEmpty()&&key.equals("completedAt")?goal.path("createdAt").asText(""):value;}
}
