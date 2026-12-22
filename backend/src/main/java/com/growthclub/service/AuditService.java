package com.growthclub.service;

import com.growthclub.common.JsonSupport;
import com.growthclub.common.Maps;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class AuditService {
  private final JdbcTemplate jdbc; private final JsonSupport json;
  public AuditService(JdbcTemplate jdbc, JsonSupport json) { this.jdbc=jdbc; this.json=json; }
  public void log(String actorId, String actorName, String action, String table, String targetId, Object detail) {
    try {
      logRequired(actorId,actorName,action,table,targetId,detail);
    } catch (Exception ignored) { /* audit must never break business response */ }
  }
  public void logRequired(String actorId,String actorName,String action,String table,String targetId,Object detail){
    jdbc.update("INSERT INTO gcw_audit_logs(actor_id,actor_name,action,target_table,target_id,detail) VALUES(?,?,?,?,?,?)",
      actorId,actorName,action,table,targetId,detail==null?null:json.write(detail));
  }
}
