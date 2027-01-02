package com.growthclub.common;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PostRichTextTest {
  static final String KEY="a".repeat(32),SRC="/api/files/public/"+KEY;
  @Test void keepsTitlesBoldParagraphsAndBothKindsOfList(){
    String html=PostRichText.clean("<h1>今日思考</h1><p>第一段<br><strong>重点</strong></p><ol><li data-list='bullet'>一</li><li data-list='bullet'>二</li></ol><ol><li>三</li></ol>",key->false);
    assertEquals("<h1>今日思考</h1><p>第一段<br><strong>重点</strong></p><ul><li>一</li><li>二</li></ul><ol><li>三</li></ol>",html);
    String plain=PostRichText.plain(html);assertTrue(plain.startsWith("今日思考\n第一段\n重点"));assertTrue(plain.contains("一\n二\n"));
  }
  @Test void stripsPastedScriptsStylesEventsLinksAndEmbeds(){
    String html=PostRichText.clean("<p style='font-size:99px' onclick='bad()'><strong>重点</strong><script>bad()</script><iframe>hidden</iframe><a href='javascript:bad()'>文字</a></p>",key->false);
    assertEquals("<p><strong>重点</strong>文字</p>",html);
  }
  @Test void mixedQuillListTypesRemainSeparateLists(){
    assertEquals("<ul><li>Bullet</li></ul><ol><li>Number</li></ol><ul><li>Next</li></ul>",PostRichText.clean("<ol><li data-list='bullet'>Bullet</li><li data-list='ordered'>Number</li><li data-list='bullet'>Next</li></ol>",key->false));
  }
  @Test void onlyApprovedManagedImagesCanBeStored(){
    String html=PostRichText.clean("<p>正文</p><img src='"+SRC+"' onerror='bad()' width='99999'>",KEY::equals);
    assertEquals("<p>正文</p><img src=\""+SRC+"\">",html);assertEquals(Set.of(KEY),PostRichText.imageKeys(html));
    for(String bad:List.of("https://example.com/a.png","data:image/png;base64,AAAA","javascript:bad()","/api/files/public/other","/api/files/public/"+KEY+"?x=1"))
      assertThrows(ApiException.class,()->PostRichText.clean("<img src='"+bad+"'>",key->true));
    assertThrows(ApiException.class,()->PostRichText.clean(html,key->false));
  }
  @Test void miniProgramNodesKeepFormattingAndResponsiveManagedImages(){
    var nodes=PostRichText.nodes("<h1>标题</h1><p><strong>重点</strong></p><ul><li>项目</li></ul><img src='"+SRC+"'>");
    assertEquals("h1",nodes.getFirst().get("name"));assertTrue(nodes.getFirst().get("attrs").toString().contains("font-size:24px"));
    assertEquals(SRC,((Map<?,?>)nodes.getLast().get("attrs")).get("src"));assertTrue(nodes.getLast().get("attrs").toString().contains("max-width:100%"));
  }
  @Test void rejectsOversizedTextAndTooManyImages(){
    assertThrows(ApiException.class,()->PostRichText.clean("x".repeat(200001),key->true));
    assertThrows(ApiException.class,()->PostRichText.clean("中".repeat(21846),key->true));
    assertThrows(ApiException.class,()->PostRichText.clean(("<img src='"+SRC+"'>").repeat(21),key->true));
  }
}
