package com.growthclub.appearance;

import com.growthclub.common.ApiException;
import javax.imageio.ImageIO;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import static com.growthclub.appearance.AppearanceContract.*;

public final class ThemeImages {
  public static final int MAX_IMAGE=10*1024*1024,MAX_ZIP=50*1024*1024,MAX_EXPANDED=100*1024*1024;
  public record Image(byte[] bytes,int width,int height,String contentType) {}
  private ThemeImages() {}
  public static Image validate(byte[] bytes,String name,Map<String,Object> slot) {
    if(bytes.length==0||bytes.length>MAX_IMAGE)throw invalid(name,"图片为空或超过 10MiB。");
    String expected=name.toLowerCase(Locale.ROOT).endsWith(".png")?"png":name.toLowerCase(Locale.ROOT).matches(".*\\.jpe?g$")?"jpeg":"";
    if(expected.isEmpty())throw invalid(name,"仅支持 PNG/JPEG 图片。");
    try(var in=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
      var readers=ImageIO.getImageReaders(in);if(!readers.hasNext())throw invalid(name,"图片无法解码。");
      var reader=readers.next();try {
        reader.setInput(in);String format=reader.getFormatName().toLowerCase(Locale.ROOT);
        if(!expected.equals(format))throw invalid(name,"文件扩展名与实际格式不一致。");
        int w=reader.getWidth(0),h=reader.getHeight(0);
        if(w<1||h<1||w>4096||h>4096)throw invalid(name,"宽高必须在 1–4096px 内。");
        if(!slot.isEmpty()) {
          if(w<64||h<64)throw invalid(name,"主题图片至少为 64px。");
          double ratio=((Number)slot.get("width")).doubleValue()/((Number)slot.get("height")).doubleValue();
          if(Math.abs((double)w/h/ratio-1)>0.03)throw invalid(name,"图片比例与槽位要求不符。");
        }
        if(reader.read(0)==null)throw invalid(name,"图片已损坏。");
        return new Image(bytes,w,h,"image/"+expected);
      }finally{reader.dispose();}
    }catch(IOException e){throw invalid(name,"图片已损坏或不完整。");}
  }
  public static Map<String,byte[]> readZip(InputStream input) {
    var entries=new LinkedHashMap<String,byte[]>();long total=0;int count=0;
    try(var zip=new ZipInputStream(input,java.nio.charset.StandardCharsets.UTF_8)) {
      ZipEntry entry;var seen=new HashSet<String>();
      while((entry=zip.getNextEntry())!=null) {
        if(++count>200)throw invalid("ZIP","条目不能超过 200 个。");String name=entry.getName();
        if(name.length()>240||name.startsWith("/")||name.contains("\\")||name.contains(":")||Arrays.stream(name.split("/",-1)).anyMatch(s->s.equals("..")||s.equals("."))||!seen.add(name))throw invalid("ZIP","路径无效或重复："+name);
        if(entry.isDirectory())continue;
        if(!name.equals("theme.json")&&!name.matches("(?:assets|previews)/[A-Za-z0-9_\\-./\\p{L}\\p{N} ]+\\.(?i:png|jpe?g)"))throw invalid(name,"只允许根目录 theme.json 及 assets/previews 内的 PNG/JPEG。");
        int limit=name.equals("theme.json")?128*1024:MAX_IMAGE;var out=new ByteArrayOutputStream();byte[] buffer=new byte[16384];int n;
        while((n=zip.read(buffer))!=-1){total+=n;if(out.size()+n>limit||total>MAX_EXPANDED)throw invalid("ZIP","解压内容超出限制。");out.write(buffer,0,n);}
        entries.put(name,out.toByteArray());zip.closeEntry();
      }
      if(!entries.containsKey("theme.json"))throw invalid("ZIP","根目录缺少 theme.json，请勿再套一层目录。");return entries;
    }catch(ApiException e){throw e;}catch(IOException|IllegalArgumentException e){throw invalid("ZIP","压缩包无法读取，请检查完整性和 UTF-8 文件名。");}
  }
}
