package com.growthclub.qa;

import com.growthclub.common.ApiException;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.stream.*;

/** Text-only importer: bounded input/expansion and no DTD or external resources. */
public final class TranscriptText {

  private static final int BYTES = 10 * 1024 * 1024,
    CHARS = 500000;

  private TranscriptText() {}

  private static ApiException invalid() {
    return ApiException.badRequest(
      "invalid_transcript",
      "请上传有效的 TXT、Markdown 或 DOCX；文件不超过 10MiB，文字不超过 50 万字。"
    );
  }

  public static String read(
    String name,
    InputStream input,
    long size
  ) throws IOException {
    if (size < 1 || size > BYTES) throw invalid();
    String filename = Objects.toString(name, "").toLowerCase(Locale.ROOT);
    byte[] bytes = input.readNBytes(BYTES + 1);
    if (bytes.length > BYTES) throw invalid();
    String result;
    if (filename.endsWith(".docx")) result = docx(bytes);
    else if (
      filename.endsWith(".txt") ||
      filename.endsWith(".md") ||
      filename.endsWith(".markdown")
    ) {
      try {
        result = StandardCharsets.UTF_8.newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes))
          .toString()
          .replaceFirst("^\uFEFF", "");
      } catch (CharacterCodingException e) {
        throw invalid();
      }
    } else throw invalid();
    if (
      result.trim().isEmpty() ||
      result.length() > CHARS ||
      result.indexOf(0) >= 0
    ) throw invalid();
    return result;
  }

  private static String docx(byte[] bytes) throws IOException {
    try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
      int entries = 0,
        total = 0;
      ZipEntry entry;
      byte[] document = null;
      while ((entry = zip.getNextEntry()) != null) {
        if (++entries > 2000) throw invalid();
        byte[] part = zip.readNBytes(BYTES * 2 + 1);
        total += part.length;
        if (total > BYTES * 2) throw invalid();
        if ("word/document.xml".equals(entry.getName())) document = part;
      }
      if (document == null) throw invalid();
      var factory = XMLInputFactory.newFactory();
      factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
      factory.setProperty(
        "javax.xml.stream.isSupportingExternalEntities",
        false
      );
      factory.setXMLResolver((a, b, c, d) -> {
        throw new XMLStreamException("External resources disabled");
      });
      var reader = factory.createXMLStreamReader(
        new ByteArrayInputStream(document)
      );
      StringBuilder out = new StringBuilder();
      boolean text = false;
      try {
        while (reader.hasNext()) {
          int event = reader.next();
          if (event == XMLStreamConstants.DTD) throw invalid();
          if (event == XMLStreamConstants.START_ELEMENT) {
            text = "t".equals(reader.getLocalName());
            if ("tab".equals(reader.getLocalName())) out.append('\t');
            if ("br".equals(reader.getLocalName())) out.append('\n');
          } else if (event == XMLStreamConstants.CHARACTERS && text) out.append(
            reader.getText()
          );
          else if (event == XMLStreamConstants.END_ELEMENT) {
            if ("p".equals(reader.getLocalName())) out.append('\n');
            text = false;
          }
          if (out.length() > CHARS) throw invalid();
        }
      } finally {
        reader.close();
      }
      return out.toString();
    } catch (XMLStreamException | ZipException e) {
      throw invalid();
    }
  }
}
