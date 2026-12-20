package com.growthclub.mapper;

import org.apache.ibatis.annotations.*;
import java.util.Map;

@Mapper
public interface FileBlobMapper {
  @Insert("INSERT INTO gcw_file_blobs(sha256,size_bytes,storage_path) VALUES(#{sha256},#{size},#{path}) ON DUPLICATE KEY UPDATE id=id")
  int ensure(@Param("sha256") String sha256, @Param("size") long size, @Param("path") String path);

  @Select("SELECT id,sha256,size_bytes AS sizeBytes,storage_path AS storagePath FROM gcw_file_blobs WHERE sha256=#{sha256} AND size_bytes=#{size} FOR UPDATE")
  Map<String,Object> lock(@Param("sha256") String sha256, @Param("size") long size);
}
