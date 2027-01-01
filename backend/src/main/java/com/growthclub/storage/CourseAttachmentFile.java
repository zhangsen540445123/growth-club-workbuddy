package com.growthclub.storage;

import org.springframework.web.multipart.MultipartFile;
import java.io.*;

public final class CourseAttachmentFile implements MultipartFile {
  private final MultipartFile file;
  private final String contentType;
  public CourseAttachmentFile(MultipartFile file){this.contentType=UploadTypes.attachment(file);this.file=file;}
  public String getName(){return file.getName();}
  public String getOriginalFilename(){return file.getOriginalFilename();}
  public String getContentType(){return contentType;}
  public boolean isEmpty(){return file.isEmpty();}
  public long getSize(){return file.getSize();}
  public byte[] getBytes()throws IOException{return file.getBytes();}
  public InputStream getInputStream()throws IOException{return file.getInputStream();}
  public void transferTo(File dest)throws IOException{file.transferTo(dest);}
}
