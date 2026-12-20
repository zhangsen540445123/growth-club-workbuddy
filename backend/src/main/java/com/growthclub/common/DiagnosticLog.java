package com.growthclub.common;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

public final class DiagnosticLog {
  private DiagnosticLog() {}

  public static String label(String value) {
    return value != null && value.matches("[A-Za-z0-9_.:/-]{1,120}") ? value : "unknown";
  }

  // Exception messages can contain complete URLs, credentials, SQL parameters or response bodies.
  public static String exceptionDetails(Throwable error) {
    StringBuilder result = new StringBuilder();
    Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    int depth = 0;
    while (error != null && seen.add(error) && depth++ < 8) {
      if (!result.isEmpty()) result.append("\nCaused by: ");
      result.append(error.getClass().getName());
      StackTraceElement[] frames = error.getStackTrace();
      for (int i = 0; i < Math.min(frames.length, 16); i++) {
        result.append("\n\tat ").append(frames[i]);
      }
      error = error.getCause();
    }
    return result.toString();
  }
}
