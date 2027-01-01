package com.growthclub.publiccontent;

import com.growthclub.common.*;
import com.growthclub.mapper.FileMapper;
import com.growthclub.storage.StorageService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CourseMaterialsTest {
  final JdbcTemplate db=mock(JdbcTemplate.class);final FileMapper files=mock(FileMapper.class);final StorageService storage=mock(StorageService.class);
  final CourseMaterials service=new CourseMaterials(db,files,storage);
  @Test void publicDetailsRequireBothPublishedAndPublicAndDoNotExposeVideoAssetIdentifiers(){
    when(db.queryForList(contains("public_access=1"),eq(4L))).thenReturn(List.of(Maps.map("id",4L,"title","Course","description","Summary","assignment","Work","assignment_html","<p>Work</p>","source_type","EXTERNAL","video_url","https://private-source/video.mp4")));
    var result=service.publicCourse(4);assertEquals(4L,result.get("courseId"));assertEquals(true,result.get("hasVideo"));assertFalse(result.containsKey("videoUrl"));assertFalse(result.containsKey("mediaAssetId"));
    verify(db).queryForList(contains("published=1 AND public_access=1 AND deleted_at IS NULL"),eq(4L));
  }
  @Test void unpublishedOrRevokedPublicCourseReturnsNotFound(){when(db.queryForList(anyString(),eq(4L))).thenReturn(List.of());assertEquals(404,assertThrows(ApiException.class,()->service.publicCourse(4)).getStatus());}
  @Test void publicAttachmentChecksCourseReferenceAndVisibilityOnEveryRead(){
    when(db.queryForObject(contains("public_access=1"),eq(Integer.class),eq(4L),eq(8L))).thenReturn(1);
    when(files.findById(8L)).thenReturn(Maps.map("id",8L,"ownerUserId","course-materials:admin:1","visibility","private"));assertEquals(8L,service.file(4,8,true).get("id"));
    when(db.queryForObject(contains("public_access=1"),eq(Integer.class),eq(4L),eq(8L))).thenReturn(0);assertThrows(ApiException.class,()->service.file(4,8,true));
  }
  @Test void unrelatedFilesCannotBePublishedAsCourseAttachments(){
    when(db.queryForObject(anyString(),eq(Integer.class),eq(4L),eq(8L))).thenReturn(1);
    when(files.findById(8L)).thenReturn(Maps.map("id",8L,"ownerUserId","member","visibility","private"));assertThrows(ApiException.class,()->service.file(4,8,true));verifyNoInteractions(storage);
  }
  @Test void publicCatalogUsesRealCoursesAndOnlyQaFromTheArticleLibrary(){
    when(db.queryForObject(anyString(),eq(Long.class),any(),any(),any())).thenReturn(0L);
    service.catalog("course","",1,20);
    verify(db).queryForList(argThat(sql->sql.contains("FROM gcw_courses WHERE published=1 AND public_access=1 AND deleted_at IS NULL")&&!sql.contains("gcw_public_contents")),eq(""),eq(""),eq(""),eq(20),eq(0));
  }
}
