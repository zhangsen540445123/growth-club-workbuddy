package com.growthclub.storage;

import com.growthclub.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import java.io.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class UploadTypesTest {
  static byte[] png(){return java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl6fWQAAAAASUVORK5CYII=");}
  MockMultipartFile file(String name,String mime,byte[] bytes){return new MockMultipartFile("file",name,mime,bytes);}
  @Test void desktopOctetStreamAndUnicodeFilenameAreRecognizedByContent(){assertEquals("image/png",UploadTypes.image(file("键盘上的理想人生.png","application/octet-stream",png())));}
  @Test void missingMimeAndMisleadingExtensionsDoNotControlImageType(){assertEquals("image/png",UploadTypes.image(file("upload.tmp",null,png())));assertThrows(ApiException.class,()->UploadTypes.image(file("looks-like.png","application/octet-stream","<html>not an image</html>".getBytes())));}
  @Test void supportedImageSignaturesAreNormalized(){assertEquals("image/jpeg",UploadTypes.image(file("upload","",new byte[]{(byte)255,(byte)216,(byte)255,1})));assertEquals("image/gif",UploadTypes.image(file("upload","","GIF89a------".getBytes())));assertEquals("image/webp",UploadTypes.image(file("upload","","RIFF0000WEBP".getBytes())));}
  @Test void pdfAndLegacyOfficeRequireExpectedSignatures(){assertEquals("application/pdf",UploadTypes.attachment(file("template.pdf","application/octet-stream","%PDF-1.7".getBytes())));byte[] ole={(byte)0xd0,(byte)0xcf,0x11,(byte)0xe0,(byte)0xa1,(byte)0xb1,0x1a,(byte)0xe1};assertEquals("application/msword",UploadTypes.attachment(file("template.doc","",ole)));assertEquals("application/vnd.ms-powerpoint",UploadTypes.attachment(file("template.ppt","",ole)));assertThrows(ApiException.class,()->UploadTypes.attachment(file("template.pdf","application/pdf","not a pdf".getBytes())));}
  byte[] zip(String... names)throws Exception{var bytes=new ByteArrayOutputStream();try(var zip=new ZipOutputStream(bytes)){for(String n:names){zip.putNextEntry(new ZipEntry(n));zip.write("<xml/>".getBytes());zip.closeEntry();}}return bytes.toByteArray();}
  @Test void officeArchivesRequireMatchingDocumentEntries()throws Exception{assertTrue(UploadTypes.attachment(file("template.docx","",zip("[Content_Types].xml","word/document.xml"))).endsWith("wordprocessingml.document"));assertTrue(UploadTypes.attachment(file("template.pptx","",zip("[Content_Types].xml","ppt/presentation.xml"))).endsWith("presentationml.presentation"));assertThrows(ApiException.class,()->UploadTypes.attachment(file("template.docx","",zip("arbitrary.txt"))));}
  @Test void macrosAndUnsafeZipPathsAreRejected()throws Exception{for(String entry:new String[]{"../escape","word/vbaProject.bin"})assertThrows(ApiException.class,()->UploadTypes.attachment(file("template.docx","",zip("[Content_Types].xml","word/document.xml",entry))));}
  @Test void emptyAndOversizedAttachmentsAreRejected(){assertThrows(ApiException.class,()->UploadTypes.attachment(file("empty.pdf","",new byte[0])));assertThrows(ApiException.class,()->UploadTypes.attachment(file("large.pdf","",new byte[20*1024*1024+1])));}
}
