package com.growthclub.vod;

import com.growthclub.common.ApiException;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.*;
import org.apache.http.impl.client.*;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.LongConsumer;
import java.util.regex.Pattern;

@Component
public class MediaDownload {
  public record Metadata(long size,String validator) {}
  private static final Pattern RANGE=Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)");
  static URI validate(String url,boolean meeting){
    try{
      URI uri=URI.create(url);String host=uri.getHost();
      if(!"https".equals(uri.getScheme())||host==null||uri.getUserInfo()!=null||(uri.getPort()!=-1&&uri.getPort()!=443))throw new IllegalArgumentException();
      if(meeting&&!(host.endsWith(".myqcloud.com")||host.endsWith(".tencentcs.com")||host.endsWith(".meeting.tencent.com")||host.endsWith(".meeting.qq.com")))throw new IllegalArgumentException();
      return uri;
    }catch(Exception e){throw VodErrors.invalid("录像下载地址不受支持，请重新查询腾讯会议文件。");}
  }
  private CloseableHttpClient client(){
    return HttpClients.custom().disableRedirectHandling().disableAutomaticRetries()
        .setDefaultRequestConfig(RequestConfig.custom().setConnectTimeout(10000).setConnectionRequestTimeout(10000).setSocketTimeout(30000).build())
        .setDnsResolver(host->{
          var addresses=InetAddress.getAllByName(host);
          for(var ip:addresses)if(ip.isAnyLocalAddress()||ip.isLoopbackAddress()||ip.isLinkLocalAddress()||ip.isSiteLocalAddress()||ip.isMulticastAddress()||ip.getHostAddress().startsWith("fc")||ip.getHostAddress().startsWith("fd"))throw new UnknownHostException("Non-public media host");
          return addresses;
        }).build();
  }
  private CloseableHttpResponse get(CloseableHttpClient client,String url,String range,String validator,boolean meeting)throws IOException{
    URI uri=validate(url,meeting);
    for(int redirects=0;redirects<5;redirects++){
      HttpGet request=new HttpGet(uri);request.setHeader("Accept-Encoding","identity");
      if(range!=null)request.setHeader("Range",range);if(validator!=null&&!validator.isBlank())request.setHeader("If-Range",validator);
      var response=client.execute(request);int status=response.getStatusLine().getStatusCode();
      if(Set.of(301,302,303,307,308).contains(status)){
        var location=response.getFirstHeader("Location");response.close();if(location==null)throw new IOException("Missing redirect");
        uri=validate(uri.resolve(location.getValue()).toString(),meeting);continue;
      }
      return response;
    }
    throw new IOException("Too many redirects");
  }
  private static String header(CloseableHttpResponse r,String name){var h=r.getFirstHeader(name);return h==null?"":h.getValue();}
  private static String validator(CloseableHttpResponse r){
    String etag=header(r,"ETag");return !etag.isBlank()&&!etag.startsWith("W/")?etag:header(r,"Last-Modified");
  }
  public Metadata describe(String url){
    try(var client=client();var response=get(client,url,"bytes=0-0",null,true)){
      int status=response.getStatusLine().getStatusCode();
      if(status==206){var matcher=RANGE.matcher(header(response,"Content-Range"));if(matcher.matches())return new Metadata(Long.parseLong(matcher.group(3)),validator(response));}
      if(status==200&&response.getEntity().getContentLength()>0)return new Metadata(response.getEntity().getContentLength(),validator(response));
      throw VodErrors.unavailable("meeting_download_unavailable","腾讯会议未返回有效的文件大小或下载权限，请刷新后重试。");
    }catch(ApiException e){throw e;}catch(Exception e){throw VodErrors.unavailable("meeting_download_unavailable","无法读取腾讯会议文件信息，请刷新后重试。");}
  }
  public void download(String url,Path target,long expected,String expectedValidator,LongConsumer checkpoint)throws IOException{
    Files.createDirectories(target.getParent());long offset=Files.exists(target)?Files.size(target):0;
    if(offset>expected)throw VodErrors.invalid("中转文件大小异常，请取消后重新导入。");
    if(offset==expected){checkpoint.accept(offset);return;}
    if(offset>0&&(expectedValidator==null||expectedValidator.isBlank())){Files.delete(target);offset=0;}
    try(var client=client();var response=get(client,url,offset>0?"bytes="+offset+"-":null,offset>0?expectedValidator:null,true)){
      int status=response.getStatusLine().getStatusCode();
      if(status!=200&&status!=206)throw new IOException("Media download rejected");
      if(offset>0&&status!=206){Files.delete(target);offset=0;}
      String currentValidator=validator(response);
      if(expectedValidator!=null&&!expectedValidator.isBlank()&&!expectedValidator.equals(currentValidator))throw VodErrors.invalid("腾讯会议文件已变化，请取消后重新导入。");
      if(status==206){var match=RANGE.matcher(header(response,"Content-Range"));if(!match.matches()||Long.parseLong(match.group(1))!=offset||Long.parseLong(match.group(3))!=expected)throw VodErrors.invalid("录像续传范围与原文件不一致。");}
      long received=offset;
      try(var input=response.getEntity().getContent();var output=Files.newOutputStream(target,StandardOpenOption.CREATE,StandardOpenOption.APPEND)){
        byte[] buffer=new byte[65536];int count;
        while((count=input.read(buffer))!=-1){received+=count;if(received>expected)throw VodErrors.invalid("录像大小超过预留空间。");output.write(buffer,0,count);checkpoint.accept(received);}
      }
      checkpoint.accept(received);if(received!=expected)throw new IOException("Incomplete download");
    }
  }
  public byte[] text(String url,int limit)throws IOException{
    try(var client=client();var response=get(client,url,null,null,true)){
      if(response.getStatusLine().getStatusCode()!=200)throw new IOException("Transcript download rejected");
      try(var input=response.getEntity().getContent()){byte[] bytes=input.readNBytes(limit+1);if(bytes.length>limit)throw VodErrors.invalid("TXT 资料超过 10MiB 限制。");return bytes;}
    }
  }
  public void probe(String url)throws IOException{
    try(var client=client();var response=get(client,url,"bytes=0-1023",null,false)){
      int status=response.getStatusLine().getStatusCode();if(status!=200&&status!=206)throw new IOException("Playback probe failed");
      if(response.getEntity()==null||response.getEntity().getContent().readNBytes(1024).length==0)throw new IOException("Empty playback stream");
    }
  }
}
