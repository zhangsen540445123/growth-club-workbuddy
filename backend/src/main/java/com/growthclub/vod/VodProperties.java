package com.growthclub.vod;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.vod")
public record VodProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("") String environment,
    @DefaultValue("cn-shanghai") String region,
    @DefaultValue("app-1000000") String appId,
    @DefaultValue("") String accessKeyId,
    @DefaultValue("") String accessKeySecret,
    @DefaultValue("") String categoryId,
    @DefaultValue("") String templateGroupId,
    @DefaultValue("oss") String outputType,
    @DefaultValue("600") int authSeconds,
    @DefaultValue("") String callbackUrl,
    @DefaultValue("") String callbackKey,
    @DefaultValue("21474836480") long stagingMaxBytes,
    @DefaultValue("7") int retentionDays,
    @DefaultValue("false") boolean workerEnabled) {
  @Override public String toString(){return "VodProperties[environment="+environment+",enabled="+enabled+"]";}
}
