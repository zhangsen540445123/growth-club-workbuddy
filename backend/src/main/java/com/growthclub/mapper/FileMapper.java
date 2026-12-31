package com.growthclub.mapper;

import org.apache.ibatis.annotations.*;
import java.util.Map;

@Mapper
public interface FileMapper {
  @Select("SELECT (SELECT COUNT(*) FROM gcw_appearance_images WHERE file_id=#{id})+(SELECT COUNT(*) FROM gcw_badge_theme_images WHERE file_id=#{id})")
  int countThemeImage(@Param("id") long id);
  @Select("SELECT user_id FROM gcw_profiles WHERE user_id=#{userId} AND status='active' FOR UPDATE")
  String lockActiveOwner(@Param("userId") String userId);
  String COLUMNS = "f.id,f.owner_user_id AS ownerUserId,f.kind,f.original_name AS originalName,f.content_type AS contentType,f.size_bytes AS sizeBytes,f.storage_path AS storagePath,f.access_key AS accessKey,f.visibility,f.created_at AS createdAt,f.blob_id AS blobId,b.storage_path AS physicalPath,b.storage_location_id AS storageLocationId";
  @Insert("INSERT INTO gcw_files(owner_user_id,kind,original_name,content_type,size_bytes,storage_path,access_key,visibility,blob_id) VALUES(#{ownerUserId},#{kind},#{originalName},#{contentType},#{sizeBytes},#{storagePath},#{accessKey},#{visibility},#{blobId})")
  @Options(useGeneratedKeys=true, keyProperty="id")
  int insert(Map<String,Object> row);
  @Select("SELECT " + COLUMNS + " FROM gcw_files f LEFT JOIN gcw_file_blobs b ON b.id=f.blob_id WHERE f.access_key=#{accessKey} AND f.deleted_at IS NULL")
  Map<String,Object> findByAccessKey(@Param("accessKey") String accessKey);
  @Select("SELECT " + COLUMNS + " FROM gcw_files f LEFT JOIN gcw_file_blobs b ON b.id=f.blob_id WHERE f.id=#{id} AND f.deleted_at IS NULL")
  Map<String,Object> findById(@Param("id") long id);
  @Select("SELECT " + COLUMNS + " FROM gcw_files f LEFT JOIN gcw_file_blobs b ON b.id=f.blob_id WHERE f.storage_path=#{path} AND f.deleted_at IS NULL LIMIT 1")
  Map<String,Object> findByPath(@Param("path") String path);
  @Delete("DELETE FROM gcw_files WHERE id=#{id}")
  int delete(@Param("id") long id);
}
