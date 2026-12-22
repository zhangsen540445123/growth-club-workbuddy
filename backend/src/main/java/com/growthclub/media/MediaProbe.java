package com.growthclub.media;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiException;
import org.springframework.stereotype.Component;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.*;

@Component
public class MediaProbe {
  private final MediaProperties props;
  private final ObjectMapper json;
  public record Info(double duration, int width, int height, String videoCodec, String audioCodec) {}
  public MediaProbe(MediaProperties props, ObjectMapper json) { this.props=props; this.json=json; }
  public Info inspect(Path path, Runnable heartbeat) {
    Process process = null;
    try {
      process = new ProcessBuilder(props.getFfprobe(),"-v","error","-protocol_whitelist","file","-max_alloc","67108864",
          "-probesize","33554432","-analyzeduration","10000000","-show_entries",
          "format=format_name,duration:format_tags=major_brand:stream=codec_type,codec_name,width,height","-of","json",path.toString())
          .redirectError(ProcessBuilder.Redirect.DISCARD).start();
      Process running=process;
      var output=new FutureTask<byte[]>(() -> running.getInputStream().readNBytes(65537));
      Thread.ofVirtual().start(output);
      long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(90);
      while (!process.waitFor(1,TimeUnit.SECONDS)) {
        heartbeat.run();
        if (System.nanoTime()>deadline || (output.isDone() && output.get().length>65536)) throw invalid();
      }
      byte[] bytes=output.get(5,TimeUnit.SECONDS);
      if(process.exitValue()!=0 || bytes.length>65536) throw invalid();
      return validate(json.readTree(bytes));
    } catch (ApiException e) { throw e; }
    catch (java.io.IOException e) { throw new ApiException(503,"media_probe_unavailable","视频检测服务不可用，请联系管理员后重试。"); }
    catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException("Video inspection interrupted",e); }
    catch (ExecutionException | TimeoutException e) { throw invalid(); }
    finally { if(process!=null&&process.isAlive())process.destroyForcibly(); }
  }
  Info validate(JsonNode document) {
    var format=document.path("format");
    String brand=format.path("tags").path("major_brand").asText("").trim().toLowerCase(java.util.Locale.ROOT);
    if(!format.path("format_name").asText().contains("mp4") || !Set.of("isom","iso2","iso3","iso4","iso5","iso6","mp41","mp42","avc1","dash","m4v","msnv").contains(brand)) throw invalid();
    double duration=format.path("duration").asDouble(0);
    int width=0,height=0; String audio=null;
    for(var stream:document.path("streams")) {
      String type=stream.path("codec_type").asText(),codec=stream.path("codec_name").asText();
      if("video".equals(type)) {
        if(!"h264".equals(codec))throw invalid();
        width=Math.max(width,stream.path("width").asInt());height=Math.max(height,stream.path("height").asInt());
      } else if("audio".equals(type)) { if(!"aac".equals(codec))throw invalid(); audio="aac"; }
    }
    if(width<=0||height<=0||duration<=0||!Double.isFinite(duration))throw invalid();
    return new Info(duration,width,height,"h264",audio);
  }
  private static ApiException invalid() { return ApiException.badRequest("media_incompatible","仅支持含 H.264 视频轨的 MP4，音频须为 AAC，也可以没有音轨；请转换后重新上传。"); }
}
