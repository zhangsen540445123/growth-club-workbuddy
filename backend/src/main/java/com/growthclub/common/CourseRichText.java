package com.growthclub.common;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;
import java.nio.charset.StandardCharsets;

public final class CourseRichText {
  private CourseRichText() {}
  public static String clean(Object value){
    String html=Maps.text(value);
    if(html.length()>100000)throw ApiException.badRequest("invalid_input","作业要求过长。");
    var doc=Jsoup.parseBodyFragment(html);
    doc.outputSettings().prettyPrint(false);
    // Quill represents both list types with ol plus data-list attributes.
    for(var list:doc.select("ol"))if(!list.children().isEmpty()&&list.children().stream().allMatch(li->"bullet".equals(li.attr("data-list"))))list.tagName("ul");
    String cleaned=Jsoup.clean(doc.body().html(),"",new Safelist().addTags("p","br","strong","b","em","i","u","s","ul","ol","li","blockquote","h2","h3"),new Document.OutputSettings().prettyPrint(false));
    if(plain(cleaned).getBytes(StandardCharsets.UTF_8).length>65535)throw ApiException.badRequest("invalid_input","作业要求过长，请缩短正文后重试。");
    return cleaned;
  }
  public static String plain(String html){
    var doc=Jsoup.parseBodyFragment(html);
    doc.select("br").forEach(br->br.replaceWith(new org.jsoup.nodes.TextNode("\n")));
    doc.select("p,li,blockquote,h2,h3").forEach(block->block.appendChild(new org.jsoup.nodes.TextNode("\n")));
    return doc.body().wholeText().trim();
  }
}
