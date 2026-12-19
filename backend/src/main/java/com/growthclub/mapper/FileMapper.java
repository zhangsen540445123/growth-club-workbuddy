package com.growthclub.mapper;

import org.apache.ibatis.annotations.*;
import java.util.Map;

@Mapper
public interface FileMapper {
  @Insert("INSERT INTO gcw_files(owner_user_id,kind,original_name,content_type,size_bytes,storage_path,access_key,visibility) VALUES(#{ownerUserId},#{kind},#{originalName},#{contentType},#{sizeBytes},#{storagePath},#{accessKey},#{visibility})")
  @Options(useGeneratedKeys=true, keyProperty="id")
  int insert(Map<String,Object> row);
  @Select("SELECT id,owner_user_id,kind,original_name,content_type,size_bytes,storage_path,access_key,visibility,created_at FROM gcw_files WHERE access_key=#{accessKey}")
  Map<String,Object> findByAccessKey(@Param("accessKey") String accessKey);
  @Select("SELECT id,owner_user_id,kind,original_name,content_type,size_bytes,storage_path,access_key,visibility,created_at FROM gcw_files WHERE storage_path=#{path} LIMIT 1")
  Map<String,Object> findByPath(@Param("path") String path);
  @Delete("DELETE FROM gcw_files WHERE id=#{id}")
  int delete(@Param("id") long id);
}
