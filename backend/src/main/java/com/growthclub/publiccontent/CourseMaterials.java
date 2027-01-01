package com.growthclub.publiccontent;

import com.growthclub.common.*;
import com.growthclub.mapper.FileMapper;
import com.growthclub.media.CourseMedia;
import com.growthclub.storage.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;

@Service
public class CourseMaterials {
  private final JdbcTemplate db;private final FileMapper files;private final StorageService storage;
  public CourseMaterials(JdbcTemplate db,FileMapper files,StorageService storage){this.db=db;this.files=files;this.storage=storage;}
  public Map<String,Object> upload(MultipartFile file){
    var result=storage.store("course-materials:"+CourseMedia.owner(),new CourseAttachmentFile(file),"private");
    return Maps.map("id",result.get("id"),"name",name(file.getOriginalFilename()),"contentType",result.get("contentType"),"size",result.get("size"));
  }
  private static String name(String value){String n=Maps.text(value).replace('\\','/');n=n.substring(n.lastIndexOf('/')+1).replaceAll("[\\p{Cntrl}]","").trim();return n.isEmpty()?"附件":n.substring(0,Math.min(255,n.length()));}
  public void save(long courseId,Object input){
    if(!(input instanceof List<?> list)||list.size()>20)throw ApiException.badRequest("invalid_attachment","每门课最多上传 20 个附件。");
    var ids=new HashSet<Long>();var rows=new ArrayList<Map<String,Object>>();
    for(Object value:list){
      if(!(value instanceof Map<?,?> m))throw invalid();Long id=Maps.longValue(m.get("id"));
      var file=id==null?null:files.findById(id);
      if(file==null||!ids.add(id)||!"private".equals(file.get("visibility"))||!Maps.text(file.get("ownerUserId")).startsWith("course-materials:")||!("course-materials:"+CourseMedia.owner()).equals(file.get("ownerUserId"))&&db.queryForObject("SELECT COUNT(*) FROM gcw_course_attachments WHERE file_id=?",Integer.class,id)==0)throw invalid();
      rows.add(Maps.map("id",id,"name",name(Maps.text(m.get("name")))));
    }
    db.update("DELETE FROM gcw_course_attachments WHERE course_id=?",courseId);int sort=0;
    for(var row:rows)db.update("INSERT INTO gcw_course_attachments(course_id,file_id,display_name,sort_order) VALUES(?,?,?,?)",courseId,row.get("id"),row.get("name"),sort++);
  }
  private ApiException invalid(){return ApiException.badRequest("invalid_attachment","附件无效、重复或不属于当前课程资源。");}
  public List<Map<String,Object>> attachments(long id){return db.queryForList("SELECT f.id,a.display_name AS name,f.content_type AS contentType,f.size_bytes AS size FROM gcw_course_attachments a JOIN gcw_files f ON f.id=a.file_id WHERE a.course_id=? AND f.deleted_at IS NULL ORDER BY a.sort_order,f.id",id);}
  public void decorate(Map<String,Object> course){course.put("attachments",attachments(Maps.longValue(course.get("id"))));}
  public Map<String,Object> publicCourse(long id){
    var rows=db.queryForList("SELECT id,year,month,title,description,assignment,assignment_html,source_type,video_url,media_asset_id,vod_asset_id FROM gcw_courses WHERE id=? AND published=1 AND public_access=1 AND deleted_at IS NULL",id);
    if(rows.isEmpty())throw missing();var c=Maps.camelMap(rows.getFirst());
    var out=Maps.map("id",id,"courseId",id,"type","course","title",c.get("title"),"summary",c.get("description"),"assignment",c.get("assignment"),"assignmentHtml",c.get("assignmentHtml"),"hasVideo",CourseMedia.hasVideo(c),"blocks",List.of());decorate(out);return out;
  }
  public Map<String,Object> file(long courseId,long fileId,boolean publicOnly){
    String access=publicOnly?" AND c.public_access=1":"";
    if(db.queryForObject("SELECT COUNT(*) FROM gcw_courses c JOIN gcw_course_attachments a ON a.course_id=c.id WHERE c.id=? AND a.file_id=? AND c.published=1 AND c.deleted_at IS NULL"+access,Integer.class,courseId,fileId)!=1)throw missing();
    var row=files.findById(fileId);if(row==null||!Maps.text(row.get("ownerUserId")).startsWith("course-materials:")||!"private".equals(row.get("visibility")))throw missing();return row;
  }
  public Map<String,Object> catalog(String type,String q,int page,int size){
    if(type!=null&&!type.isBlank()&&!Set.of("course","qa").contains(type))throw ApiException.badRequest("invalid_input","内容类型无效。");
    if(q!=null&&q.length()>100)throw ApiException.badRequest("invalid_input","搜索词过长。");
    page=Math.min(Math.max(page,1),100000);size=Math.min(Math.max(size,1),50);
    // Historical course and article tables can use different utf8mb4 collations.
    String courses="SELECT id,id AS courseId,'course' AS type,title COLLATE utf8mb4_unicode_ci AS title,description COLLATE utf8mb4_unicode_ci AS summary,sort_order AS rank_order,NULL AS coverImageId FROM gcw_courses WHERE published=1 AND public_access=1 AND deleted_at IS NULL";
    String qa="SELECT id,NULL AS courseId,'qa' AS type,published_title COLLATE utf8mb4_unicode_ci AS title,published_summary COLLATE utf8mb4_unicode_ci AS summary,published_sort AS rank_order,JSON_EXTRACT(published,'$.coverImageId') AS coverImageId FROM gcw_public_contents WHERE type='qa' AND published IS NOT NULL";
    String source="course".equals(type)?courses:"qa".equals(type)?qa:courses+" UNION ALL "+qa;
    String query=" FROM ("+source+") catalog WHERE (?='' OR title LIKE CONCAT('%',?,'%') OR summary LIKE CONCAT('%',?,'%'))";String term=q==null?"":q;
    long count=db.queryForObject("SELECT COUNT(*)"+query,Long.class,term,term,term);
    var items=db.queryForList("SELECT id,courseId,type,title,summary,coverImageId"+query+" ORDER BY rank_order,type,id LIMIT ? OFFSET ?",term,term,term,size,(page-1)*size);
    return Maps.map("items",items,"total",count,"page",page,"size",size,"hasMore",(long)page*size<count);
  }
  private ApiException missing(){return ApiException.notFound("course_unpublished","课程不存在、未公开或已下架。");}
}
