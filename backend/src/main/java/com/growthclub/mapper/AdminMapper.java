package com.growthclub.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.Map;

@Mapper
public interface AdminMapper {
  @Select("SELECT id, username, password_hash AS passwordHash, display_name AS displayName, role, status, linked_profile_user_id AS linkedProfileUserId, last_login_at AS lastLoginAt FROM sys_admin_users WHERE username=#{username} LIMIT 1")
  Map<String,Object> findByUsername(@Param("username") String username);

  @Select("SELECT id, username, password_hash AS passwordHash, display_name AS displayName, role, status, linked_profile_user_id AS linkedProfileUserId, last_login_at AS lastLoginAt FROM sys_admin_users WHERE id=#{id}")
  Map<String,Object> findById(@Param("id") long id);

  @Insert("INSERT INTO sys_admin_users(username,password_hash,display_name,role,status) VALUES(#{username},#{passwordHash},#{displayName},#{role},#{status})")
  int insert(Map<String,Object> row);

  @Update("UPDATE sys_admin_users SET last_login_at=NOW(3) WHERE id=#{id}")
  int touchLogin(@Param("id") long id);

  @Update("UPDATE sys_admin_users SET display_name=#{displayName}, role=#{role}, status=#{status}, linked_profile_user_id=#{linkedProfileUserId}, password_hash=COALESCE(#{passwordHash},password_hash), updated_at=NOW(3) WHERE id=#{id}")
  int update(Map<String,Object> row);

  @Select("SELECT id, username, display_name AS displayName, role, status, linked_profile_user_id AS linkedProfileUserId, last_login_at AS lastLoginAt, created_at AS createdAt FROM sys_admin_users ORDER BY id")
  List<Map<String,Object>> list();

  @Select("SELECT COUNT(*) FROM sys_admin_users WHERE username=#{username}")
  int countByUsername(@Param("username") String username);
}
