package com.growthclub.annualgoals;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix="app.time-manager")
public class TimeManagerProperties {
  private boolean enabled;
  private String baseUrl="";
  private String ak="";
  private String sk="";
}
