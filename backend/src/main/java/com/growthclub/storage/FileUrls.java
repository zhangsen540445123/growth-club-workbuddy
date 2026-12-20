package com.growthclub.storage;

public final class FileUrls {
  private FileUrls() {}

  public static String publicUrl(String base, String key) {
    String root = base == null ? "" : base.trim().replaceAll("/+$", "");
    if (root.endsWith("/api/files")) root = root.substring(0, root.length() - 10);
    else if (root.endsWith("/api")) root = root.substring(0, root.length() - 4);
    return root + "/api/files/public/" + key;
  }
}
