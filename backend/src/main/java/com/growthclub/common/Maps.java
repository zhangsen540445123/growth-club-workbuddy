package com.growthclub.common;

import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Small helpers for MyBatis Map rows and V2.2 JSON projections. */
public final class Maps {
  private Maps() {}

  public static boolean flag(Object value) {
    if (value == null) return false;
    if (value instanceof Boolean b) return b;
    if (value instanceof Number n) return n.intValue() != 0;
    String s = String.valueOf(value).trim();
    return "1".equals(s) || "true".equalsIgnoreCase(s) || "yes".equalsIgnoreCase(s);
  }

  public static int integer(Object value, int fallback) {
    if (value == null) return fallback;
    if (value instanceof Number n) return n.intValue();
    try { return Integer.parseInt(String.valueOf(value).trim()); }
    catch (Exception e) { return fallback; }
  }

  public static Long longValue(Object value) {
    if (value == null || "".equals(value)) return null;
    if (value instanceof Number n) return n.longValue();
    try { return Long.parseLong(String.valueOf(value).trim()); }
    catch (Exception e) { return null; }
  }

  public static String string(Object value) {
    return value == null ? null : String.valueOf(value);
  }

  public static String text(Object value) {
    String s = string(value);
    return s == null ? "" : s;
  }

  public static Integer nullableInt(Object value) {
    if (value == null || "".equals(value)) return null;
    if (value instanceof Number n) return n.intValue();
    try { return Integer.parseInt(String.valueOf(value).trim()); }
    catch (Exception e) { return null; }
  }

  /** Formats LocalDate/Date/Timestamp/ISO string to the old front-end's camelCase date shape (keep all fields). */
  public static Object dateValue(Object value) {
    if (value == null) return null;
    if (value instanceof LocalDate d) return d.toString();
    if (value instanceof LocalDateTime dt) return dt.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    if (value instanceof OffsetDateTime dt) return dt.toLocalDateTime().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    if (value instanceof java.sql.Timestamp ts) return ts.toLocalDateTime().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    if (value instanceof java.sql.Date d) return d.toLocalDate().toString();
    if (value instanceof java.sql.Time t) return t.toLocalTime().toString();
    return value;
  }

  /** Deep-normalise JDBC/MyBatis map values to JSON-friendly values without dropping keys. */
  public static Map<String,Object> jsonMap(Map<String,Object> row) {
    Map<String,Object> out = new LinkedHashMap<>();
    if (row == null) return out;
    for (Map.Entry<String,Object> e : row.entrySet()) out.put(e.getKey(), jsonValue(e.getValue()));
    return out;
  }

  public static List<Map<String,Object>> jsonList(List<Map<String,Object>> rows) {
    List<Map<String,Object>> out = new ArrayList<>();
    if (rows != null) for (Map<String,Object> row : rows) out.add(jsonMap(row));
    return out;
  }

  public static Object jsonValue(Object value) {
    if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) return value;
    if (value instanceof LocalDate || value instanceof LocalDateTime || value instanceof OffsetDateTime
      || value instanceof java.sql.Timestamp || value instanceof java.sql.Date || value instanceof java.sql.Time) return dateValue(value);
    if (value instanceof Map<?,?> m) {
      Map<String,Object> o = new LinkedHashMap<>();
      for (Map.Entry<?,?> e : m.entrySet()) o.put(String.valueOf(e.getKey()), jsonValue(e.getValue()));
      return o;
    }
    if (value instanceof Collection<?> c) {
      List<Object> o = new ArrayList<>();
      for (Object x : c) o.add(jsonValue(x));
      return o;
    }
    if (value instanceof byte[] b) return Base64.getEncoder().encodeToString(b);
    return value;
  }

  public static Map<String,Object> map(Object... kv) {
    Map<String,Object> m = new LinkedHashMap<>();
    for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
    return m;
  }

  public static String camelKey(String key) {
    if (key == null) return null;
    if (key.indexOf('_') < 0) return key;
    StringBuilder sb = new StringBuilder();
    boolean upper = false;
    for (int i = 0; i < key.length(); i++) {
      char c = key.charAt(i);
      if (c == '_') { upper = true; continue; }
      sb.append(upper ? Character.toUpperCase(c) : c);
      upper = false;
    }
    return sb.toString();
  }

  /** Normalise MyBatis/JDBC map keys to the V2.2 camelCase JSON shape. */
  public static Map<String,Object> camelMap(Map<String,Object> row) {
    Map<String,Object> out = new LinkedHashMap<>();
    if (row == null) return out;
    for (Map.Entry<String,Object> e : row.entrySet()) out.put(camelKey(e.getKey()), jsonValue(e.getValue()));
    return out;
  }

  public static List<Map<String,Object>> camelList(List<Map<String,Object>> rows) {
    List<Map<String,Object>> out = new ArrayList<>();
    if (rows != null) for (Map<String,Object> row : rows) out.add(camelMap(row));
    return out;
  }

  public static int boolInt(boolean value) { return value ? 1 : 0; }

  public static String keep(Object value, String fallback) {
    String s = string(value) == null ? "" : String.valueOf(value).trim();
    return s.isEmpty() ? fallback : s;
  }
}
