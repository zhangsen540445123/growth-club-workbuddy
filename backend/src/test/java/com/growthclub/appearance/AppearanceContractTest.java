package com.growthclub.appearance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.*;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.util.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class AppearanceContractTest {
  final AppearanceContract contract=new AppearanceContract(new ObjectMapper());
  AppearanceContractTest()throws Exception{}
  Map<String,Object> input(){return Maps.map("schemaVersion",1,"name","Orange","basePreset","orange-light-v1.3");}
  @Test void presetFillsNewFieldsAndSnapshotIsIndependent(){var first=contract.normalize(input());assertEquals("#EE7421",AppearanceContract.map(first.get("tokens")).get("brand"));AppearanceContract.map(first.get("tokens")).put("brand","#123456");assertEquals("#EE7421",AppearanceContract.map(contract.normalize(input()).get("tokens")).get("brand"));assertEquals(210,AppearanceContract.map(AppearanceContract.map(first.get("styles")).get("admin")).get("sidebarWidth"));}
  @Test void rejectsUnknownFieldsUnsafeColorsAndOutOfRangeStyles(){var input=input();input.put("token",Map.of());assertThrows(ApiException.class,()->contract.normalize(input));input.remove("token");input.put("tokens",Map.of("brand","red;display:none"));assertThrows(ApiException.class,()->contract.normalize(input));input.put("tokens",Map.of());input.put("styles",Map.of("member",Map.of("bodyFontSize",99)));assertThrows(ApiException.class,()->contract.normalize(input));input.put("styles",Map.of("member",Map.of("bodyFontSize",15.1)));assertThrows(ApiException.class,()->contract.normalize(input));}
  @Test void newerSchemaAndUnknownSlotCannotSilentlySucceed(){var input=input();input.put("schemaVersion",2);assertThrows(ApiException.class,()->contract.normalize(input));input.put("schemaVersion",1);input.put("assets",Map.of("unknown","assets/a.png"));assertThrows(ApiException.class,()->contract.normalize(input));}
  static byte[] png(int w,int h)throws Exception{var out=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB),"png",out);return out.toByteArray();}
  static byte[] zip(Map<String,byte[]> entries)throws Exception{var out=new ByteArrayOutputStream();try(var zip=new ZipOutputStream(out)){for(var e:entries.entrySet()){zip.putNextEntry(new ZipEntry(e.getKey()));zip.write(e.getValue());zip.closeEntry();}}return out.toByteArray();}
  @Test void validatesActualImageAndSlotRatioBeforeDecodingLargeFiles()throws Exception{var slot=AppearanceContract.map(contract.slots().get("member.heroTree"));assertEquals(360,ThemeImages.validate(png(360,390),"tree.png",slot).width());assertThrows(ApiException.class,()->ThemeImages.validate(png(100,100),"tree.png",slot));assertThrows(ApiException.class,()->ThemeImages.validate(png(100,100),"fake.jpg",Map.of()));assertThrows(ApiException.class,()->ThemeImages.validate(png(4097,1),"large.png",Map.of()));assertThrows(ApiException.class,()->ThemeImages.validate(new byte[5],"bad.png",Map.of()));}
  @Test void zipRequiresRootManifestAndRejectsTraversalAndCode()throws Exception{assertThrows(ApiException.class,()->ThemeImages.readZip(new ByteArrayInputStream(zip(Map.of("nested/theme.json",new byte[0])))));assertThrows(ApiException.class,()->ThemeImages.readZip(new ByteArrayInputStream(zip(Map.of("../theme.json",new byte[0])))));assertThrows(ApiException.class,()->ThemeImages.readZip(new ByteArrayInputStream(zip(Map.of("theme.json","{}".getBytes(),"assets/code.svg","<svg/>".getBytes())))));var accepted=ThemeImages.readZip(new ByteArrayInputStream(zip(Map.of("theme.json","{}".getBytes(),"assets/tree.png",png(100,100)))));assertEquals(2,accepted.size());}
  @Test void trustedArtworkAndAtlasAreAvailableAndBounded()throws Exception{var resources=new ThemeResources(contract);for(String preset:List.of("forest-original-v1","orange-light-v1.3"))for(String slot:contract.slots().keySet())assertNotNull(ImageIO.read(new ByteArrayInputStream(resources.builtin(preset,slot))));var bytes=resources.icons(List.of("EE7421","F2AC62","716B63","716B63","EE7421","FFFFFF","F2AC62"));var image=ImageIO.read(new ByteArrayInputStream(bytes));assertEquals(27*66,image.getWidth());assertEquals(7*66,image.getHeight());var previous=resources.icons(List.of("EE7421","F2AC62","716B63","716B63","EE7421","FFFFFF","F2AC62","302F2C","30688A"));assertEquals(9*66,ImageIO.read(new ByteArrayInputStream(previous)).getHeight());var current=resources.icons(List.of("EE7421","F2AC62","716B63","716B63","EE7421","FFFFFF","F2AC62","302F2C","30688A","613415"));assertEquals(10*66,ImageIO.read(new ByteArrayInputStream(current)).getHeight());assertThrows(ApiException.class,()->resources.icons(List.of("red")));}
}
