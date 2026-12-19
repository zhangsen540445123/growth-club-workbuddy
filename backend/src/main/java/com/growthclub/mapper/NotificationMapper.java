package com.growthclub.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.Map;

@Mapper
public interface NotificationMapper {
  @Insert("INSERT INTO gcw_notifications(user_id,title,body,kind,target_type,target_id) VALUES(#{userId},#{title},#{body},#{kind},#{targetType},#{targetId}) ON DUPLICATE KEY UPDATE title=VALUES(title)")
  int insert(@Param("userId") String userId, @Param("title") String title, @Param("body") String body,
             @Param("kind") String kind, @Param("targetType") String targetType, @Param("targetId") String targetId);

  @Select("SELECT id,title,body,kind,target_type AS targetType,target_id AS targetId,read_at AS readAt,created_at AS createdAt,CASE WHEN read_at IS NULL THEN 0 ELSE 1 END AS isRead FROM gcw_notifications WHERE user_id=#{userId} ORDER BY created_at DESC")
  List<Map<String,Object>> listByUser(@Param("userId") String userId);

  @Update("UPDATE gcw_notifications SET read_at=NOW(3) WHERE id=#{id} AND user_id=#{userId} AND read_at IS NULL")
  int markRead(@Param("id") long id, @Param("userId") String userId);

  @Update("UPDATE gcw_notifications SET read_at=NOW(3) WHERE user_id=#{userId} AND read_at IS NULL")
  int markAllRead(@Param("userId") String userId);

  @Select("SELECT COUNT(*) FROM gcw_notifications WHERE user_id=#{userId} AND read_at IS NULL")
  int unreadCount(@Param("userId") String userId);

  @Delete("DELETE FROM gcw_notifications WHERE target_type=#{targetType} AND target_id=#{targetId}")
  int deleteByTarget(@Param("targetType") String targetType, @Param("targetId") String targetId);
}
