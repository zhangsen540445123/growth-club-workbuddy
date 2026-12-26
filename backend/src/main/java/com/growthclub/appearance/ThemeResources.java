package com.growthclub.appearance;

import com.github.benmanes.caffeine.cache.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.List;
import static com.growthclub.appearance.AppearanceContract.*;

@Component
public class ThemeResources {
  private final AppearanceContract contract;
  private final Cache<String,byte[]> atlas=Caffeine.newBuilder().maximumSize(32).build();
  public ThemeResources(AppearanceContract contract){this.contract=contract;}
  public byte[] builtin(String preset,String slot) {
    contract.preset(preset);if(!contract.slots().containsKey(slot))throw invalid("slot","图片槽位不存在。");
    String file=String.valueOf(map(contract.slots().get(slot)).get("builtin"));
    try(var in=new ClassPathResource("appearance/builtins/"+preset+"/"+file).getInputStream()){return in.readAllBytes();}
    catch(IOException e){throw new IllegalStateException("Missing built-in theme image",e);}
  }
  public byte[] icons(List<String> colors) {
    int roles=map(contract.schema().get("iconRoles")).size();
    if((colors.size()!=7&&colors.size()!=9&&colors.size()!=roles)||colors.stream().anyMatch(c->!c.matches("[0-9a-fA-F]{6}")))throw invalid("colors","图标颜色参数无效。");
    return atlas.get(String.join("-",colors),key->{
      var names=new ArrayList<>(contract.iconNames());int cell=66;var sheet=new BufferedImage(names.size()*cell,colors.size()*cell,BufferedImage.TYPE_INT_ARGB);
      for(int column=0;column<names.size();column++)try(var in=new ClassPathResource("appearance/icons/"+names.get(column)+".png").getInputStream()) {
        var source=ImageIO.read(in);var scaled=new BufferedImage(cell,cell,BufferedImage.TYPE_INT_ARGB);var g=scaled.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);g.drawImage(source,0,0,cell,cell,null);g.dispose();
        for(int row=0;row<colors.size();row++){int rgb=Integer.parseInt(colors.get(row),16);for(int y=0;y<cell;y++)for(int x=0;x<cell;x++)sheet.setRGB(column*cell+x,row*cell+y,(scaled.getRGB(x,y)&0xff000000)|rgb);}
      }catch(IOException e){throw new IllegalStateException("Missing theme icon",e);}
      try(var out=new ByteArrayOutputStream()){ImageIO.write(sheet,"png",out);return out.toByteArray();}catch(IOException e){throw new IllegalStateException(e);}
    });
  }
}
