package com.growthclub.common;

import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.jsoup.safety.Safelist;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;

public final class PostRichText {
  private PostRichText() {}
  private static final String IMAGE="/api/files/public/";
  private static final Map<String,String> STYLES=Map.of(
    "h1","font-size:24px;font-weight:bold;line-height:1.5;margin:18px 0 10px;",
    "h2","font-size:20px;font-weight:bold;line-height:1.5;margin:16px 0 8px;",
    "h3","font-size:18px;font-weight:bold;line-height:1.5;margin:14px 0 8px;",
    "p","margin:0 0 12px;", "ul","padding-left:24px;margin:8px 0;list-style-type:disc;",
    "ol","padding-left:24px;margin:8px 0;list-style-type:decimal;",
    "li","margin:4px 0;", "img","max-width:100%;height:auto;display:block;margin:12px 0;",
    "blockquote","margin:12px 0;padding-left:12px;border-left:3px solid #a8b5a0;");
  public static String clean(Object value,Predicate<String> allowedImage){
    String html=Maps.text(value);
    if(html.length()>200000)throw invalid("笔记内容过长，请分篇发布。");
    var doc=Jsoup.parseBodyFragment(html);doc.outputSettings().prettyPrint(false);
    doc.select("script,style,iframe,object,svg").remove();
    for(var list:doc.select("ol"))if(list.children().stream().anyMatch(li->li.hasAttr("data-list"))){
      Element group=null;
      for(var item:new ArrayList<>(list.children())){
        String tag="bullet".equals(item.attr("data-list"))?"ul":"ol";
        if(group==null||!tag.equals(group.tagName())){group=new Element(tag);list.before(group);}
        group.appendChild(item);
      }
      list.remove();
    }
    if(doc.select("img").size()>20)throw invalid("每篇笔记最多插入 20 张图片。");
    for(var img:doc.select("img")){
      String key=imageKey(img.attr("src"));
      if(key==null||!allowedImage.test(key))throw invalid("配图无效或不属于当前笔记，请重新上传图片。");
      img.attr("src",IMAGE+key);
    }
    String result=Jsoup.clean(doc.body().html(),"",new Safelist().addTags("p","br","strong","b","em","i","u","s","ul","ol","li","blockquote","h1","h2","h3","img").addAttributes("img","src"),new Document.OutputSettings().prettyPrint(false));
    if(plain(result).getBytes(StandardCharsets.UTF_8).length>65535)throw invalid("笔记内容过长，请分篇发布。");
    return result;
  }
  private static ApiException invalid(String message){return ApiException.badRequest("invalid_post_content",message);}
  public static String imageKey(String source){return source!=null&&source.matches("/api/files/public/[a-f0-9]{32}")?source.substring(IMAGE.length()):null;}
  public static Set<String> imageKeys(Object html){
    var keys=new HashSet<String>();
    for(var img:Jsoup.parseBodyFragment(Maps.text(html)).select("img")){String key=imageKey(img.attr("src"));if(key!=null)keys.add(key);}
    return keys;
  }
  public static String plain(String html){
    var doc=Jsoup.parseBodyFragment(html);
    doc.select("br").forEach(br->br.replaceWith(new TextNode("\n")));
    doc.select("p,li,blockquote,h1,h2,h3").forEach(block->block.appendChild(new TextNode("\n")));
    return doc.body().wholeText().trim();
  }
  public static List<Map<String,Object>> nodes(Object html){return nodes(Jsoup.parseBodyFragment(Maps.text(html)).body());}
  private static List<Map<String,Object>> nodes(Element parent){
    var out=new ArrayList<Map<String,Object>>();
    for(Node node:parent.childNodes()){
      if(node instanceof TextNode text)out.add(Maps.map("type","text","text",text.getWholeText()));
      else if(node instanceof Element e){
        var attrs=new LinkedHashMap<String,Object>();
        if(STYLES.containsKey(e.tagName()))attrs.put("style",STYLES.get(e.tagName()));
        if(e.tagName().equals("img")){String key=imageKey(e.attr("src"));if(key==null)continue;attrs.put("src",IMAGE+key);}
        out.add(Maps.map("type","node","name",e.tagName(),"attrs",attrs,"children",nodes(e)));
      }
    }
    return out;
  }
}
