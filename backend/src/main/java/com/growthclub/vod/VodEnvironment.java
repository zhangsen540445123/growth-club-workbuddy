package com.growthclub.vod;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.Set;

@Component
public class VodEnvironment {
  private final JdbcTemplate jdbc;
  private final VodProperties props;
  public VodEnvironment(JdbcTemplate jdbc,VodProperties props){this.jdbc=jdbc;this.props=props;}
  public void check(){
    if(!props.enabled())throw VodErrors.unavailable("vod_disabled","腾讯会议视频导入尚未启用。");
    if(!Set.of("test","prod").contains(props.environment())||props.appId().isBlank())
      throw VodErrors.unavailable("vod_config_invalid","VOD 环境或应用配置不完整。");
    var rows=jdbc.queryForList("SELECT environment,app_id FROM gcw_vod_environment WHERE id=1");
    if(rows.size()!=1||!props.environment().equals(rows.getFirst().get("environment"))||!props.appId().equals(rows.getFirst().get("app_id")))
      throw VodErrors.unavailable("vod_environment_mismatch","VOD 数据归属与当前环境不一致，请管理员核对后启用。");
    Integer paused=jdbc.queryForObject("SELECT paused FROM gcw_media_control WHERE id=1",Integer.class);
    if(paused==null||paused!=0)throw VodErrors.unavailable("media_maintenance","数据恢复期间暂停视频操作。");
  }
  @org.springframework.transaction.annotation.Transactional
  public void initialize(){
    jdbc.queryForMap("SELECT paused FROM gcw_media_control WHERE id=1 FOR UPDATE");
    if(!props.enabled()||!Set.of("test","prod").contains(props.environment())||props.appId().isBlank())
      throw VodErrors.unavailable("vod_config_invalid","请先配置 VOD 环境和应用。");
    // Never relabel a restored database or existing cloud resources.
    if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_vod_environment",Integer.class)==0){
      if(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_vod_assets",Integer.class)!=0)throw VodErrors.conflict("已有视频数据，不能自动绑定环境。");
      jdbc.update("INSERT IGNORE INTO gcw_vod_environment(id,environment,app_id) VALUES(1,?,?)",props.environment(),props.appId());
    }
    check();
    jdbc.update("UPDATE gcw_vod_environment SET operations_paused=0 WHERE id=1");
  }
  public void configured(){
    check();
    if(jdbc.queryForObject("SELECT operations_paused FROM gcw_vod_environment WHERE id=1",Integer.class)!=0)
      throw VodErrors.unavailable("vod_restored_paused","备份恢复后导入任务已暂停，请核对环境及云端资源后重新启用。");
    validateSettings();
  }
  public void validateSettings(){
    boolean callbackUrl=!props.callbackUrl().isBlank(),callbackKey=!props.callbackKey().isBlank();
    if(callbackUrl!=callbackKey)throw VodErrors.unavailable("vod_config_invalid","VOD 回调地址和密钥必须同时配置或同时留空。");
    if(callbackUrl){
      try{var uri=java.net.URI.create(props.callbackUrl());if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||uri.getFragment()!=null)throw new IllegalArgumentException();}
      catch(IllegalArgumentException error){throw VodErrors.unavailable("vod_config_invalid","VOD 回调地址必须是完整的 HTTPS 地址。");}
    }
    if(!props.enabled()||!Set.of("test","prod").contains(props.environment())||props.appId().isBlank()
        ||!props.categoryId().matches("[1-9][0-9]*")||!props.templateGroupId().matches("[a-fA-F0-9]{32}")||props.authSeconds()<60||props.authSeconds()>3600
        ||!Set.of("oss","cdn").contains(props.outputType())||props.stagingMaxBytes()<=0||props.retentionDays()<1)
      throw VodErrors.unavailable("vod_config_invalid","请配置本环境的 VOD 分类、转码模板、播放鉴权时长及中转空间上限。");
  }
}
