package com.growthclub.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class WechatUserIds {
  private WechatUserIds() {}
  public static String fromOpenid(String openid) {
    try{return "wx_"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(openid.getBytes(StandardCharsets.UTF_8))).substring(0,30);}
    catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
  }
}
