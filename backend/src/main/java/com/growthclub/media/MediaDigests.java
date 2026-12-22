package com.growthclub.media;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class MediaDigests {
  private MediaDigests() {}
  public static MessageDigest sha256() {
    try { return MessageDigest.getInstance("SHA-256"); }
    catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }
  public static String hex(byte[] bytes) { return HexFormat.of().formatHex(bytes); }
  public static String text(String text) { return hex(sha256().digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
}
