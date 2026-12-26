package com.growthclub.badges;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix="app.badge-themes")
public record BadgeThemeProperties(long maxZipBytes, int maxEntries, int maxImages, int maxDepth, long maxExpandedBytes) {
  public BadgeThemeProperties {
    if(maxZipBytes<=0) maxZipBytes=20L*1024*1024;
    if(maxEntries<=0) maxEntries=200;
    if(maxImages<=0) maxImages=100;
    if(maxDepth<=0) maxDepth=5;
    if(maxExpandedBytes<=0) maxExpandedBytes=64L*1024*1024;
  }
}
