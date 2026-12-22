package com.growthclub.media;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.LinkedHashMap;
import java.util.Map;

@ConfigurationProperties(prefix = "app.media")
public class MediaProperties {
  private boolean enabled = false;
  private String defaultLocation = "local-media";
  private long maxBytes = 2147483648L;
  private int chunkBytes = 8388608;
  private long expirySeconds = 86400;
  private long grantSeconds = 1800;
  private long minFreeBytes = 21474836480L;
  private double minFreeRatio = 0.15;
  private String ffprobe = "ffprobe";
  private Map<String, Location> locations = new LinkedHashMap<>();
  public static class Location {
    private String provider = "local";
    private String root;
    private String volumeId;
    private boolean requireSeparateFilesystem = true;
    private String internalPrefix = "/_media/local/";
    public String getProvider() { return provider; }
    public void setProvider(String v) { provider = v; }
    public String getRoot() { return root; }
    public void setRoot(String v) { root = v; }
    public String getVolumeId() { return volumeId; }
    public void setVolumeId(String v) { volumeId = v; }
    public boolean isRequireSeparateFilesystem() { return requireSeparateFilesystem; }
    public void setRequireSeparateFilesystem(boolean v) { requireSeparateFilesystem = v; }
    public String getInternalPrefix() { return internalPrefix; }
    public void setInternalPrefix(String v) { internalPrefix = v; }
  }
  public boolean isEnabled() { return enabled; }
  public void setEnabled(boolean v) { enabled = v; }
  public String getDefaultLocation() { return defaultLocation; }
  public void setDefaultLocation(String v) { defaultLocation = v; }
  public long getMaxBytes() { return maxBytes; }
  public void setMaxBytes(long v) { maxBytes = v; }
  public int getChunkBytes() { return chunkBytes; }
  public void setChunkBytes(int v) { chunkBytes = v; }
  public long getExpirySeconds() { return expirySeconds; }
  public void setExpirySeconds(long v) { expirySeconds = v; }
  public long getGrantSeconds() { return grantSeconds; }
  public void setGrantSeconds(long v) { grantSeconds = v; }
  public long getMinFreeBytes() { return minFreeBytes; }
  public void setMinFreeBytes(long v) { minFreeBytes = v; }
  public double getMinFreeRatio() { return minFreeRatio; }
  public void setMinFreeRatio(double v) { minFreeRatio = v; }
  public String getFfprobe() { return ffprobe; }
  public void setFfprobe(String v) { ffprobe = v; }
  public Map<String, Location> getLocations() { return locations; }
  public void setLocations(Map<String, Location> v) { locations = v; }
}
