package com.growthclub.media;

import com.growthclub.common.*;
import com.growthclub.mapper.MemberMapper;
import com.growthclub.security.CurrentIdentityResolver;
import com.growthclub.service.MemberService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class PublicCourseMediaTest {
  final String assetId="11111111-1111-4111-8111-111111111111",token="a".repeat(43);
  final JdbcTemplate db=mock(JdbcTemplate.class);final MemberService members=mock(MemberService.class);final CurrentIdentityResolver identities=mock(CurrentIdentityResolver.class);
  final StorageLocations locations=mock(StorageLocations.class);final MediaUploads uploads=mock(MediaUploads.class);final LocalMediaDisk disk=mock(LocalMediaDisk.class);
  final CourseMedia media=new CourseMedia(db,members,mock(MemberMapper.class),identities,locations,new MediaProperties(),uploads);
  void storedAsset(){when(db.queryForList(contains("FROM gcw_media_assets"),eq(assetId))).thenReturn(List.of(Maps.map("id",assetId,"storage_location_id","legacy-upload","object_key","fixture/video")));when(locations.get("legacy-upload")).thenReturn(disk);when(disk.readable("fixture/video")).thenReturn(true);when(disk.internalRedirect("fixture/video")).thenReturn("/internal/fixture/video");}
  @Test void publicUploadPlaybackCreatesOnlyACourseBoundGuestGrant(){
    storedAsset();when(db.queryForList(contains("FROM gcw_courses WHERE id=? AND published=1 AND public_access=1"),eq(4L))).thenReturn(List.of(Maps.map("source_type","UPLOAD","media_asset_id",assetId)));
    var descriptor=media.publicPlayback(4);assertTrue(Maps.text(descriptor.get("url")).startsWith("/api/media/stream/"));
    verify(db).update(startsWith("INSERT INTO gcw_media_grants"),anyString(),eq(assetId),eq(4L),eq("public-course"),eq("guest"),eq("play"),anyLong());verifyNoInteractions(members,identities);
  }
  @Test void guestStreamRechecksPublicFlagPublishedStateDeletionAndAssetAssociation(){
    storedAsset();when(db.queryForList(contains("FROM gcw_media_grants"),anyString())).thenReturn(List.of(Maps.map("actor_id","public-course","actor_type","guest","course_id",4L,"asset_id",assetId,"purpose","play")));
    when(db.queryForObject(contains("published=1 AND public_access=1 AND deleted_at IS NULL AND source_type='UPLOAD' AND media_asset_id=?"),eq(Integer.class),eq(4L),eq(assetId))).thenReturn(1);
    assertEquals("/internal/fixture/video",media.stream(token).get("X-Accel-Redirect"));verifyNoInteractions(identities);
    when(db.queryForObject(contains("published=1 AND public_access=1 AND deleted_at IS NULL AND source_type='UPLOAD' AND media_asset_id=?"),eq(Integer.class),eq(4L),eq(assetId))).thenReturn(0);
    assertEquals("media_access_revoked",assertThrows(ApiException.class,()->media.stream(token)).getErrorCode());
  }
  @Test void guestGrantsCannotBeUsedWithoutTheirCourse(){
    storedAsset();when(db.queryForList(contains("FROM gcw_media_grants"),anyString())).thenReturn(List.of(Maps.map("actor_id","public-course","actor_type","guest","asset_id",assetId)));
    assertThrows(ApiException.class,()->media.stream(token));verifyNoInteractions(identities);
  }
  @Test void missingOrNonpublicCourseNeverGeneratesAGrant(){when(db.queryForList(contains("FROM gcw_courses"),eq(4L))).thenReturn(List.of());assertThrows(ApiException.class,()->media.publicPlayback(4));verify(db,never()).update(startsWith("INSERT INTO gcw_media_grants"),any(Object[].class));}
}
