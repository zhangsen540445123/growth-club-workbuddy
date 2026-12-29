package com.growthclub.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.Map;

@Mapper
public interface PublicContentMapper {
  String FILTER = "<where><if test='!admin'>published IS NOT NULL</if><if test='type != null'> AND type=#{type}</if><if test='q != null'> AND <choose><when test='admin'>JSON_UNQUOTE(JSON_EXTRACT(draft,'$.title')) LIKE CONCAT('%',#{q},'%')</when><otherwise>(published_title LIKE CONCAT('%',#{q},'%') OR published_summary LIKE CONCAT('%',#{q},'%') OR CAST(published AS CHAR) LIKE CONCAT('%',#{q},'%'))</otherwise></choose></if></where>";
  @Select("<script>SELECT id,type,draft,published,revision,published_at AS publishedAt,updated_at AS updatedAt FROM gcw_public_contents " + FILTER + " ORDER BY <choose><when test='admin'>updated_at DESC, id DESC</when><otherwise>published_sort ASC,id DESC</otherwise></choose> LIMIT #{size} OFFSET #{offset}</script>")
  List<Map<String,Object>> list(@Param("admin") boolean admin,@Param("type") String type,@Param("q") String q,@Param("size") int size,@Param("offset") int offset);
  @Select("<script>SELECT COUNT(*) FROM gcw_public_contents " + FILTER + "</script>")
  long count(@Param("admin") boolean admin,@Param("type") String type,@Param("q") String q);
  @Select("SELECT id,type,draft,published,revision,published_at AS publishedAt FROM gcw_public_contents WHERE id=#{id}")
  Map<String,Object> find(long id);
  @Select("SELECT id,type,draft,published,revision,published_at AS publishedAt FROM gcw_public_contents WHERE id=#{id} FOR UPDATE")
  Map<String,Object> lock(long id);
  @Insert("INSERT INTO gcw_public_contents(type,draft) VALUES(#{type},#{draft})")
  @Options(useGeneratedKeys=true,keyProperty="id")
  int insert(Map<String,Object> row);
  @Update("UPDATE gcw_public_contents SET draft=#{draft},revision=revision+1,updated_at=NOW(3) WHERE id=#{id} AND revision=#{revision}")
  int save(@Param("id") long id,@Param("revision") int revision,@Param("draft") String draft);
  @Update("UPDATE gcw_public_contents SET published=draft,published_title=#{title},published_summary=#{summary},published_sort=#{sort},published_at=NOW(3),revision=revision+1,updated_at=NOW(3) WHERE id=#{id}")
  int publish(@Param("id") long id,@Param("title") String title,@Param("summary") String summary,@Param("sort") int sort);
  @Update("UPDATE gcw_public_contents SET published=NULL,published_title=NULL,published_summary=NULL,published_at=NULL,revision=revision+1,updated_at=NOW(3) WHERE id=#{id}")
  int unpublish(long id);
  @Insert("INSERT INTO gcw_public_images(file_id) VALUES(#{fileId})")
  @Options(useGeneratedKeys=true,keyProperty="id")
  int insertImage(Map<String,Object> row);
  @Select("SELECT file_id FROM gcw_public_images WHERE id=#{id}")
  Long imageFile(long id);
  @Delete("DELETE FROM gcw_public_content_images WHERE content_id=#{id} AND version_kind=#{kind}")
  int clearRefs(@Param("id") long id,@Param("kind") String kind);
  @Insert("INSERT INTO gcw_public_content_images(content_id,image_id,version_kind) VALUES(#{id},#{imageId},#{kind})")
  int addRef(@Param("id") long id,@Param("imageId") long imageId,@Param("kind") String kind);
  @Select("SELECT COUNT(*) FROM gcw_public_content_images r JOIN gcw_public_contents c ON c.id=r.content_id WHERE r.content_id=#{id} AND r.image_id=#{imageId} AND r.version_kind='published' AND c.published IS NOT NULL")
  int publishedImage(@Param("id") long id,@Param("imageId") long imageId);
}
