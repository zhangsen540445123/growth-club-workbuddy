package com.growthclub.vod;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.tencent-meeting")
public record MeetingProperties(
    @DefaultValue("") String appId,
    @DefaultValue("") String sdkId,
    @DefaultValue("") String secretId,
    @DefaultValue("") String secretKey,
    @DefaultValue("wemeeting9012617") String operatorId) {
  @Override public String toString(){return "MeetingProperties[configured="+!appId.isBlank()+"]";}
}
