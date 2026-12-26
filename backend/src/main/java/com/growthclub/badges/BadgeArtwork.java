package com.growthclub.badges;

import com.growthclub.common.ApiException;
import javax.imageio.ImageIO;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.zip.CRC32;

public final class BadgeArtwork {
  public static final int MAX_BYTES=2*1024*1024;
  private BadgeArtwork() {}
  public record Dimensions(int width,int height) {}

  public static Dimensions validate(byte[] bytes) {
    if(bytes.length>MAX_BYTES) throw invalid("每张图片不能超过 2MiB。");
    byte[] signature={(byte)137,80,78,71,13,10,26,10};
    if(bytes.length<33||!Arrays.equals(signature,Arrays.copyOf(bytes,8))) throw invalid("仅支持透明静态 PNG 图片。");
    boolean end=false,header=false;
    for(int offset=8;offset<bytes.length;) {
      if(bytes.length-offset<12) throw invalid("PNG 文件已损坏。");
      int length=ByteBuffer.wrap(bytes,offset,4).getInt();
      if(length<0||length>bytes.length-offset-12) throw invalid("PNG 文件已损坏。");
      String type=new String(bytes,offset+4,4,StandardCharsets.US_ASCII);
      if(!header) {
        if(!type.equals("IHDR")||length!=13) throw invalid("PNG 文件缺少有效头部。");
        int w=ByteBuffer.wrap(bytes,offset+8,4).getInt(),h=ByteBuffer.wrap(bytes,offset+12,4).getInt();
        if(w!=h||w<256||w>2048) throw invalid("图片须为 256–2048px 的正方形。");
        header=true;
      }
      if(type.equals("acTL")) throw invalid("不支持 APNG 动图，请上传静态 PNG。");
      CRC32 crc=new CRC32();crc.update(bytes,offset+4,length+4);
      if(crc.getValue()!=Integer.toUnsignedLong(ByteBuffer.wrap(bytes,offset+8+length,4).getInt())) throw invalid("PNG 校验失败，文件已损坏。");
      offset+=length+12;
      if(type.equals("IEND")){if(length!=0||offset!=bytes.length) throw invalid("PNG 文件尾部无效。");end=true;break;}
    }
    if(!end) throw invalid("PNG 文件不完整。");
    try {
      var image=ImageIO.read(new ByteArrayInputStream(bytes));
      if(image==null||!image.getColorModel().hasAlpha()) throw invalid("图片必须包含透明背景。");
      boolean transparent=false,visible=false;
      for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++) {
        int alpha=image.getRGB(x,y)>>>24;
        transparent|=alpha==0;visible|=alpha>0;
      }
      if(!transparent||!visible) throw invalid("图片须包含透明背景和可见徽章内容。");
      return new Dimensions(image.getWidth(),image.getHeight());
    }catch(IOException e){throw invalid("PNG 无法解码。");}
  }

  public static String matchName(String filename) {
    String name=filename.replace('\\','/');name=name.substring(name.lastIndexOf('/')+1);
    int dot=name.lastIndexOf('.');if(dot>=0)name=name.substring(0,dot);
    return Normalizer.normalize(name,Normalizer.Form.NFC).trim().replaceFirst("^\\d+[-_\\s]+", "").trim();
  }
  static ApiException invalid(String message){return ApiException.badRequest("invalid_badge_artwork",message);}
}
