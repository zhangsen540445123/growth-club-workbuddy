package com.growthclub.appearance;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.util.*;

@Component
public class AppearanceContract {
  private final ObjectMapper mapper;
  private final Map<String,Object> contract;
  public AppearanceContract(ObjectMapper mapper) throws IOException {
    this.mapper=mapper;
    try(var in=new ClassPathResource("appearance/contract.json").getInputStream()) {
      contract=mapper.readValue(in,new TypeReference<>(){});
    }
  }
  public Map<String,Object> schema(){return copy(contract);}
  @SuppressWarnings("unchecked") static Map<String,Object> map(Object value){return value instanceof Map<?,?>?(Map<String,Object>)value:Map.of();}
  public Map<String,Object> copy(Map<String,Object> value){return mapper.convertValue(value,new TypeReference<>(){});}
  public Map<String,Object> preset(String id){var p=map(map(contract.get("presets")).get(id));if(p.isEmpty())throw invalid("basePreset","不支持此基础预设。");return copy(p);}
  public Map<String,Object> slots(){return map(contract.get("assetSlots"));}
  public Set<String> iconNames(){return new LinkedHashSet<>(((List<?>)contract.get("iconNames")).stream().map(String::valueOf).toList());}
  public Map<String,Object> normalize(Map<String,Object> input) {
    keys(input,Set.of("schemaVersion","name","description","basePreset","tokens","styles","assets","previews"),"");
    if(!(input.get("schemaVersion") instanceof Number n)||n.doubleValue()!=1)throw invalid("schemaVersion","仅支持皮肤规范 V1。");
    String name=text(input.get("name"),"name",1,120),base=text(input.get("basePreset"),"basePreset",1,64);
    var preset=preset(base);var out=new LinkedHashMap<String,Object>();
    out.put("schemaVersion",1);out.put("name",name);out.put("description",text(input.getOrDefault("description",""),"description",0,500));out.put("basePreset",base);
    var tokens=map(preset.get("tokens"));var overrides=object(input,"tokens");keys(overrides,map(contract.get("tokenLabels")).keySet(),"tokens.");
    for(var e:overrides.entrySet()) {
      if(!(e.getValue() instanceof String color)||!color.matches("#[0-9a-fA-F]{6}"))throw invalid("tokens."+e.getKey(),"颜色必须是 #RRGGBB。");
      tokens.put(e.getKey(),color.toUpperCase(Locale.ROOT));
    }
    out.put("tokens",tokens);var styles=map(preset.get("styles"));var incoming=object(input,"styles");keys(incoming,Set.of("member","admin"),"styles.");
    for(String scope:List.of("member","admin")) {
      var values=object(incoming,scope);var rules=map(map(contract.get("styleRules")).get(scope));keys(values,rules.keySet(),"styles."+scope+".");
      for(var e:values.entrySet()) {
        var rule=map(rules.get(e.getKey()));
        if(!(e.getValue() instanceof Number v)||!Double.isFinite(v.doubleValue())||v.doubleValue()<((Number)rule.get("min")).doubleValue()||v.doubleValue()>((Number)rule.get("max")).doubleValue())throw invalid("styles."+scope+"."+e.getKey(),"数值超出允许范围。");
        double steps=(v.doubleValue()-((Number)rule.get("min")).doubleValue())/((Number)rule.get("step")).doubleValue();
        if(Math.abs(steps-Math.rint(steps))>0.00001)throw invalid("styles."+scope+"."+e.getKey(),"数值不符合步长。");
        map(styles.get(scope)).put(e.getKey(),v);
      }
    }
    out.put("styles",styles);var assets=object(input,"assets");keys(assets,slots().keySet(),"assets.");
    for(var e:assets.entrySet())if(!(e.getValue() instanceof String s)||s.isBlank()||s.length()>255)throw invalid("assets."+e.getKey(),"图片引用无效。");
    out.put("assets",new LinkedHashMap<>(assets));var previews=object(input,"previews");keys(previews,Set.of("member","admin"),"previews.");
    for(var e:previews.entrySet())if(!(e.getValue() instanceof String s)||s.isBlank())throw invalid("previews."+e.getKey(),"预览图片引用无效。");
    out.put("previews",new LinkedHashMap<>(previews));return out;
  }
  static Map<String,Object> object(Map<String,Object> source,String key){if(!source.containsKey(key))return new LinkedHashMap<>();if(!(source.get(key) instanceof Map<?,?>))throw invalid(key,"必须为 JSON 对象。");return map(source.get(key));}
  static void keys(Map<String,Object> source,Set<String> allowed,String prefix){for(String key:source.keySet())if(!allowed.contains(key))throw invalid(prefix+key,"未知字段，请检查规范或字段拼写。");}
  static String text(Object value,String field,int min,int max){if(!(value instanceof String s)||s.trim().length()<min||s.trim().length()>max)throw invalid(field,"文字长度必须为 "+min+"–"+max+"。");return s.trim();}
  public static ApiException invalid(String field,String reason){return ApiException.badRequest("invalid_appearance",field+"："+reason);}
}
