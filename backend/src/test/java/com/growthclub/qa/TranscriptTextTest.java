package com.growthclub.qa;

import static org.junit.jupiter.api.Assertions.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import org.junit.jupiter.api.Test;

class TranscriptTextTest {

  @Test
  void acceptsUtf8AndRejectsInvalidOrOversize() throws Exception {
    var b = "测试逐字稿".getBytes(StandardCharsets.UTF_8);
    assertEquals(
      "测试逐字稿",
      TranscriptText.read("a.md", new ByteArrayInputStream(b), b.length)
    );
    assertThrows(RuntimeException.class, () ->
      TranscriptText.read("a.exe", new ByteArrayInputStream(b), b.length)
    );
    assertThrows(RuntimeException.class, () ->
      TranscriptText.read(
        "a.txt",
        new ByteArrayInputStream(new byte[] { (byte) 0xff }),
        1
      )
    );
    assertThrows(RuntimeException.class, () ->
      TranscriptText.read("a.txt", new ByteArrayInputStream(b), 11000000)
    );
  }

  byte[] doc(String xml) throws Exception {
    var b = new ByteArrayOutputStream();
    try (var z = new ZipOutputStream(b)) {
      z.putNextEntry(new ZipEntry("word/document.xml"));
      z.write(xml.getBytes(StandardCharsets.UTF_8));
      z.closeEntry();
    }
    return b.toByteArray();
  }

  @Test
  void docxTextOnly() throws Exception {
    byte[] b = doc(
      "<w:document xmlns:w='http://schemas.openxmlformats.org/wordprocessingml/2006/main'><w:p><w:r><w:t>文字</w:t></w:r></w:p></w:document>"
    );
    assertEquals(
      "文字\n",
      TranscriptText.read("a.docx", new ByteArrayInputStream(b), b.length)
    );
  }

  @Test
  void rejectsDtd() throws Exception {
    byte[] b = doc(
      "<!DOCTYPE a [<!ENTITY x SYSTEM 'file:///never-read'>]><a><t>&x;</t></a>"
    );
    assertThrows(RuntimeException.class, () ->
      TranscriptText.read("a.docx", new ByteArrayInputStream(b), b.length)
    );
  }
}
