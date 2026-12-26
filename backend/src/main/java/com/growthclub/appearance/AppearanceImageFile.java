package com.growthclub.appearance;

import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.file.Files;

/** Internal validated theme image; ordinary uploads retain their existing size limits. */
public record AppearanceImageFile(String filename,byte[] content,String contentType) implements MultipartFile {
  public String getName(){return "file";}
  public String getOriginalFilename(){return filename;}
  public String getContentType(){return contentType;}
  public boolean isEmpty(){return content.length==0;}
  public long getSize(){return content.length;}
  public byte[] getBytes(){return content.clone();}
  public InputStream getInputStream(){return new ByteArrayInputStream(content);}
  public void transferTo(File dest)throws IOException{Files.write(dest.toPath(),content);}
}
