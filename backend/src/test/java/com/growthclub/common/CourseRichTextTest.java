package com.growthclub.common;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CourseRichTextTest {
  @Test void preservesParagraphsAndEmphasis(){String html=CourseRichText.clean("<p>第一段</p><p><strong>重点</strong><br>下一行</p>");assertTrue(html.contains("<strong>重点</strong>"));String text=CourseRichText.plain(html);assertTrue(text.contains("第一段\n"));assertTrue(text.contains("重点\n下一行"));}
  @Test void removesScriptsAttributesImagesAndEmbeddedContent(){String html=CourseRichText.clean("<p onclick='bad()'>Hello<script>evil()</script><img src=x onerror=bad()><iframe>hidden</iframe><a href='javascript:bad()'>safe text</a></p>");assertFalse(html.contains("script"));assertFalse(html.contains("onclick"));assertFalse(html.contains("iframe"));assertFalse(html.contains("<img"));assertFalse(html.contains("href"));assertTrue(html.contains("safe text"));}
  @Test void convertsQuillBulletListsBeforeRemovingEditorAttributes(){String html=CourseRichText.clean("<ol><li data-list='bullet'>One</li><li data-list='bullet'><strong>Two</strong></li></ol>");assertTrue(html.startsWith("<ul>"));assertFalse(html.contains("data-list"));assertTrue(html.contains("<strong>Two</strong>"));}
  @Test void rejectsExcessivelyLargeContent(){assertThrows(ApiException.class,()->CourseRichText.clean("x".repeat(100001)));}
  @Test void validatesThePlainTextColumnByteLimit(){String text="中".repeat(21845);assertDoesNotThrow(()->CourseRichText.clean("<p>"+text+"</p>"));assertThrows(ApiException.class,()->CourseRichText.clean("<p>"+text+"中</p>"));}
  @Test void acceptsFormattingWithoutCountingMarkupAgainstThePlainTextLimit(){assertDoesNotThrow(()->CourseRichText.clean("<p><strong>"+"x".repeat(65535)+"</strong></p>"));}
}
