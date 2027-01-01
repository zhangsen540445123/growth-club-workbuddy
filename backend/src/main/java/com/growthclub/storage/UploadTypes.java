package com.growthclub.storage;

import com.growthclub.common.ApiException;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

public final class UploadTypes {
  private UploadTypes() {}
  public static String image(MultipartFile file) {
    byte[] b;
    try (var in=file.getInputStream()) { b=in.readNBytes(16); }
    catch(IOException e) { throw new IllegalStateException("Cannot read upload",e); }
    if(starts(b,0x89,0x50,0x4e,0x47,13,10,26,10))return "image/png";
    if(starts(b,0xff,0xd8,0xff))return "image/jpeg";
    String ascii=new String(b,StandardCharsets.ISO_8859_1);
    if(ascii.startsWith("GIF87a")||ascii.startsWith("GIF89a"))return "image/gif";
    if(ascii.startsWith("RIFF")&&ascii.length()>=12&&ascii.substring(8,12).equals("WEBP"))return "image/webp";
    throw ApiException.badRequest("invalid_image_type","请选择 JPG、PNG、WebP 或 GIF 图片，文件内容与扩展名需一致。");
  }
  private static boolean starts(byte[] b,int... prefix){if(b.length<prefix.length)return false;for(int i=0;i<prefix.length;i++)if((b[i]&255)!=prefix[i])return false;return true;}
  public static String attachment(MultipartFile file) {
    if(file==null||file.isEmpty()||file.getSize()>20L*1024*1024)throw ApiException.badRequest("invalid_attachment","附件不能为空且不能超过 20 MB。");
    try { return image(file); } catch(ApiException ignored) {}
    String name=Objects.toString(file.getOriginalFilename(),"").toLowerCase(Locale.ROOT);
    byte[] b;
    try(var in=file.getInputStream()){b=in.readNBytes(8);}catch(IOException e){throw new IllegalStateException(e);}
    if(name.endsWith(".pdf")&&new String(b,StandardCharsets.ISO_8859_1).startsWith("%PDF-"))return "application/pdf";
    if(starts(b,0xd0,0xcf,0x11,0xe0,0xa1,0xb1,0x1a,0xe1)){
      if(name.endsWith(".doc"))return "application/msword";
      if(name.endsWith(".ppt"))return "application/vnd.ms-powerpoint";
    }
    String family=name.endsWith(".docx")?"word":name.endsWith(".pptx")?"ppt":"";
    if(!family.isEmpty()&&starts(b,0x50,0x4b,3,4)){
      boolean content=false,main=false;int count=0;long expanded=0;
      try(var zip=new ZipInputStream(file.getInputStream())){
        ZipEntry entry;byte[] buffer=new byte[8192];
        while((entry=zip.getNextEntry())!=null){
          if(++count>3000)throw new IOException("Too many entries");
          String n=entry.getName();
          if(n.contains("..")||n.startsWith("/")||n.contains("\\")||n.toLowerCase(Locale.ROOT).endsWith("vbaproject.bin"))throw new IOException("Unsafe document");
          content|=n.equals("[Content_Types].xml");main|=n.equals(family.equals("word")?"word/document.xml":"ppt/presentation.xml");
          int size;while((size=zip.read(buffer))!=-1)if((expanded+=size)>100L*1024*1024)throw new IOException("Document too large");
        }
        if(content&&main)return family.equals("word")?"application/vnd.openxmlformats-officedocument.wordprocessingml.document":"application/vnd.openxmlformats-officedocument.presentationml.presentation";
      }catch(IOException e){throw ApiException.badRequest("invalid_attachment","文档格式无效或解压后过大。");}
    }
    throw ApiException.badRequest("invalid_attachment","仅支持图片、Word、PDF 和 PowerPoint 文件。");
  }
}
