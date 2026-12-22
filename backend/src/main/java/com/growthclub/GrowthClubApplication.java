package com.growthclub;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication
@ConfigurationPropertiesScan
@MapperScan("com.growthclub.mapper")
@EnableCaching
@org.springframework.scheduling.annotation.EnableScheduling
public class GrowthClubApplication {
  public static void main(String[] args) {
    SpringApplication.run(GrowthClubApplication.class, args);
  }
}
