package com.growthclub.publiccontent;

import com.growthclub.config.SecurityConfig;
import com.growthclub.security.*;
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

@WebMvcTest(controllers=PublicContentController.class)
@ContextConfiguration(classes={SecurityConfig.class,PublicContentController.class})
@Import(JwtAuthenticationFilter.class)
class PublicContentSecurityTest {
  @Autowired MockMvc mvc;
  @MockitoBean PublicContentService service;
  @MockitoBean StorageService storage;
  @MockitoBean JwtService jwt;
  @MockitoBean CurrentIdentityResolver identities;
  @Test void publicListIsUsableWithoutLogin()throws Exception{when(service.list(false,null,null,1,20)).thenReturn(Map.of("items",List.of()));mvc.perform(get("/public/contents")).andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isArray());}
  @Test void pendingTokensCannotReachMemberOrAdministrationRoutes()throws Exception{
    when(jwt.parse("pending")).thenReturn(new AuthPrincipal("open","wechat_pending","pending","User"));
    for(String route:List.of("/member/state","/member/posts","/admin/public-contents","/admin/public-contents/images/1"))mvc.perform(get(route).header("Authorization","Bearer pending")).andExpect(status().isUnauthorized());
    mvc.perform(post("/admin/public-contents").contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
    verifyNoInteractions(service);
  }
}
