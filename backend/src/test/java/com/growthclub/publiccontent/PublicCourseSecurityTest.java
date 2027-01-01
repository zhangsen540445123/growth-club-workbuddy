package com.growthclub.publiccontent;

import com.growthclub.config.SecurityConfig;
import com.growthclub.media.CourseMedia;
import com.growthclub.security.*;
import com.growthclub.service.MemberService;
import com.growthclub.storage.StorageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers=CourseMaterialsController.class)
@ContextConfiguration(classes={SecurityConfig.class,CourseMaterialsController.class})
@Import(JwtAuthenticationFilter.class)
class PublicCourseSecurityTest {
  @Autowired MockMvc mvc;
  @MockitoBean CourseMaterials materials;@MockitoBean MemberService members;@MockitoBean CourseMedia media;@MockitoBean StorageService storage;
  @MockitoBean JwtService jwt;@MockitoBean CurrentIdentityResolver identities;
  @Test void explicitPublicCourseAndPlaybackAreReachableWithoutLogin()throws Exception{
    when(materials.publicCourse(4)).thenReturn(Map.of("id",4,"title","Public course"));when(media.publicPlayback(4)).thenReturn(Map.of("url","https://example.test/video.mp4"));
    mvc.perform(get("/public/courses/4")).andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(4));
    mvc.perform(get("/public/courses/4/playback")).andExpect(status().isOk());verify(media).publicPlayback(4);verifyNoInteractions(members);
  }
  @Test void privateMemberAndAdminRoutesStillRequireAuthentication()throws Exception{
    mvc.perform(get("/member/courses/4/attachments/8")).andExpect(status().isUnauthorized());
    mvc.perform(multipart("/admin/course-attachments").file("file",new byte[]{1})).andExpect(status().isUnauthorized());
    verifyNoInteractions(materials,media,storage);
  }
  @Test void publicLibraryIsAccessibleAndUsesTheNewCatalogContract()throws Exception{
    when(materials.catalog(null,"",1,20)).thenReturn(Map.of("items",List.of(Map.of("id",4,"courseId",4,"type","course"))));
    mvc.perform(get("/public/library")).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].courseId").value(4));
  }
}
