package com.growthclub.vod;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;
import java.util.List;

public interface VodCloud {
  void verifyConfiguration();
  final class Ticket {
    public final String videoId,endpoint,bucket,key,accessKeyId,accessKeySecret,securityToken;
    public Ticket(String videoId,String endpoint,String bucket,String key,String accessKeyId,String accessKeySecret,String securityToken){
      this.videoId=videoId;this.endpoint=endpoint;this.bucket=bucket;this.key=key;
      this.accessKeyId=accessKeyId;this.accessKeySecret=accessKeySecret;this.securityToken=securityToken;
    }
    @Override public String toString(){return "VodUploadTicket[redacted]";}
  }
  record Part(int number,String etag,long size) {}
  record Variant(String url,String format,String definition,int width,int height,double bitrate) {}
  JsonNode info(String videoId,String referenceId);
  Ticket create(String referenceId,String title,long size);
  Ticket refresh(String videoId);
  String begin(Ticket ticket);
  List<Part> parts(Ticket ticket,String uploadId);
  Part upload(Ticket ticket,String uploadId,int number,Path file,long offset,long size);
  void complete(Ticket ticket,String uploadId,List<Part> parts);
  List<Variant> playback(String videoId);
  void delete(String videoId);
}
