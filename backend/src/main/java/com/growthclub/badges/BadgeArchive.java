package com.growthclub.badges;

import com.growthclub.common.ApiException;
import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

final class BadgeArchive {
  record Entry(String name,byte[] bytes,BadgeArtwork.Dimensions dimensions,String status,String reason) {}
  static List<Entry> read(Path path,BadgeThemeProperties limits) throws IOException {
    // UTF-8 is authoritative; GB18030 supports common Windows-created Chinese archives.
    try {return read(path,limits,StandardCharsets.UTF_8);}
    catch(IllegalArgumentException|ZipException utf8) {
      try{return read(path,limits,Charset.forName("GB18030"));}
      catch(IllegalArgumentException|ZipException gb) {
        try{return read(path,limits,Charset.forName("CP437"));}
        catch(IllegalArgumentException|ZipException bad){throw BadgeArtwork.invalid("ZIP 已损坏、被加密或文件名编码无法读取。");}
      }
    }
  }
  private static List<Entry> read(Path path,BadgeThemeProperties limits,Charset charset) throws IOException {
    List<Entry> entries=new ArrayList<>();long total=0;int count=0,images=0;
    try(ZipFile zip=new ZipFile(path.toFile(),charset)) {
      var all=zip.entries();
      while(all.hasMoreElements()) {
        ZipEntry entry=all.nextElement();String name=entry.getName().replace('\\','/');
        if(name.length()>512)throw BadgeArtwork.invalid("ZIP 条目路径过长。");
        if(++count>limits.maxEntries()) throw BadgeArtwork.invalid("ZIP 条目数超过限制。");
        String[] segments=name.split("/",-1);
        if(name.startsWith("/")||name.indexOf('\0')>=0||name.matches("^[A-Za-z]:.*")||Arrays.asList(segments).contains("..")||Arrays.asList(segments).contains(".")) throw BadgeArtwork.invalid("ZIP 含不安全的路径。");
        if(segments.length-(entry.isDirectory()?1:0)>limits.maxDepth()) throw BadgeArtwork.invalid("ZIP 目录层级超过限制。");
        if(entry.isDirectory()) continue;
        String base=name.substring(name.lastIndexOf('/')+1),lower=base.toLowerCase(Locale.ROOT);
        boolean system=name.startsWith("__MACOSX/")||base.startsWith(".")||lower.equals("thumbs.db")||lower.equals("desktop.ini");
        boolean png=!system&&lower.endsWith(".png");
        if(png&&++images>limits.maxImages()) throw BadgeArtwork.invalid("ZIP 候选图片数超过限制。");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();long size=0;CRC32 crc=new CRC32();
        try(InputStream in=zip.getInputStream(entry)) {
          byte[] buffer=new byte[16384];int n;
          while((n=in.read(buffer))!=-1) {
            total+=n;size+=n;crc.update(buffer,0,n);
            if(total>limits.maxExpandedBytes()) throw BadgeArtwork.invalid("ZIP 实际解压大小超过限制。");
            if(png&&size<=BadgeArtwork.MAX_BYTES)bytes.write(buffer,0,n);
          }
        }
        if(size!=entry.getSize()||crc.getValue()!=entry.getCrc()) throw BadgeArtwork.invalid("ZIP 条目校验失败。");
        if(!png){entries.add(new Entry(name,null,null,"ignored",system?"系统文件":"非 PNG 图片、总览或说明文件"));continue;}
        try {
          if(size>BadgeArtwork.MAX_BYTES)throw BadgeArtwork.invalid("图片超过 2MiB。");
          byte[] content=bytes.toByteArray();var dimensions=BadgeArtwork.validate(content);
          entries.add(new Entry(name,content,dimensions,"valid",""));
        } catch(ApiException invalid){entries.add(new Entry(name,null,null,"invalid",invalid.getMessage()));}
      }
    }
    return entries;
  }
}
