package com.growthclub.annualgoals;

import com.fasterxml.jackson.core.type.TypeReference;
import com.growthclub.common.JsonSupport;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AnnualGoalArchives {
  private AnnualGoalArchives() {}
  public static int currentYear() { return LocalDate.now(ZoneId.of("Asia/Shanghai")).getYear(); }
  public static List<String> local(Object raw, int year, JsonSupport json) {
    Map<String,Object> archive = raw instanceof Map<?,?> map ? cast(map) : json.read(raw == null ? null : raw.toString(), new TypeReference<Map<String,Object>>(){}, Map.of());
    Object value = archive.get("goalsByYear") instanceof Map<?,?> years ? years.get(String.valueOf(year)) : null;
    var result = new ArrayList<String>();
    for (int i=0;i<9;i++) result.add(value instanceof List<?> list && i<list.size() && list.get(i) instanceof String text ? text : "");
    return result;
  }
  private static Map<String,Object> cast(Map<?,?> source) {
    Map<String,Object> result=new java.util.LinkedHashMap<>(); source.forEach((key,value)->result.put(String.valueOf(key),value)); return result;
  }
}
