package com.growthclub.badges;

import com.growthclub.common.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class BadgeArtworkTest {
  @TempDir Path root;
  static byte[] png(int width,int height,boolean alpha,boolean visible)throws IOException {
    var image=new BufferedImage(width,height,alpha?BufferedImage.TYPE_INT_ARGB:BufferedImage.TYPE_INT_RGB);
    if(visible)for(int y=40;y<height-40;y++)for(int x=40;x<width-40;x++)image.setRGB(x,y,0xff78966d);
    var out=new ByteArrayOutputStream();ImageIO.write(image,"png",out);return out.toByteArray();
  }
  static byte[] zip(Map<String,byte[]> entries,Charset charset)throws IOException {
    var out=new ByteArrayOutputStream();try(var zip=new ZipOutputStream(out,charset)){for(var entry:entries.entrySet()){zip.putNextEntry(new ZipEntry(entry.getKey()));zip.write(entry.getValue());zip.closeEntry();}}return out.toByteArray();
  }
  @Test void validatesActualPixelsAndTransparency()throws Exception {
    assertEquals(new BadgeArtwork.Dimensions(256,256),BadgeArtwork.validate(png(256,256,true,true)));
    for(byte[] invalid:List.of(png(255,255,true,true),png(256,300,true,true),png(256,256,false,true),png(256,256,true,false),"fake PNG".getBytes(),new byte[BadgeArtwork.MAX_BYTES+1]))assertThrows(ApiException.class,()->BadgeArtwork.validate(invalid));
    byte[] corrupt=png(256,256,true,true);corrupt[50]^=1;assertThrows(ApiException.class,()->BadgeArtwork.validate(corrupt));
  }
  @Test void rejectsApngAndTrailingPayload()throws Exception {
    byte[] png=png(256,256,true,true);var out=new ByteArrayOutputStream();out.write(png,0,33);var data=new java.io.DataOutputStream(out);data.writeInt(8);data.writeBytes("acTL");data.writeLong(0);data.writeInt(0);out.write(png,33,png.length-33);
    assertThrows(ApiException.class,()->BadgeArtwork.validate(out.toByteArray()));
    assertThrows(ApiException.class,()->BadgeArtwork.validate(Arrays.copyOf(png,png.length+1)));
  }
  @Test void namesUseExactCurrentNameAfterOptionalNumericPrefix(){
    for(String name:List.of("第一步.png","01-第一步.png","nested/01_第一步.PNG"," 01-第一步 .png"))assertEquals("第一步",BadgeArtwork.matchName(name));
    assertNotEquals("第一步",BadgeArtwork.matchName("第一步副本.png"));
  }
  @Test void chineseZipEncodingsAndInvalidCandidatesAreReported()throws Exception {
    for(String charset:List.of("UTF-8","GB18030")){
      Path archive=root.resolve(charset+".zip");Files.write(archive,zip(Map.of("一层/01-第一步.png",png(256,256,true,true),"bad.png","wrong".getBytes(),"总览.jpg","overview".getBytes()),Charset.forName(charset)));
      var result=BadgeArchive.read(archive,new BadgeThemeProperties(0,0,0,0,0));
      assertEquals(1,result.stream().filter(e->e.status().equals("valid")).count());assertEquals(1,result.stream().filter(e->e.status().equals("invalid")).count());assertEquals(1,result.stream().filter(e->e.status().equals("ignored")).count());assertTrue(result.stream().anyMatch(e->e.name().equals("一层/01-第一步.png")));
    }
  }
  @Test void traversalDepthCountsAndActualExpandedBytesAreBounded()throws Exception {
    for(String name:List.of("../first.png","C:/first.png","/first.png","a/../../first.png","a/b/c/d/e/f.png")){
      Path archive=root.resolve(UUID.randomUUID()+".zip");Files.write(archive,zip(Map.of(name,png(256,256,true,true)),Charset.forName("UTF-8")));
      assertThrows(ApiException.class,()->BadgeArchive.read(archive,new BadgeThemeProperties(0,0,0,0,0)));
    }
    Path archive=root.resolve("large.zip");Files.write(archive,zip(Map.of("ignored.txt",new byte[8192]),Charset.forName("UTF-8")));
    assertThrows(ApiException.class,()->BadgeArchive.read(archive,new BadgeThemeProperties(0,0,0,0,1024)));
    Files.write(archive,zip(Map.of("a.txt",new byte[0],"b.txt",new byte[0]),Charset.forName("UTF-8")));
    assertThrows(ApiException.class,()->BadgeArchive.read(archive,new BadgeThemeProperties(0,1,0,0,0)));
  }
}
