package com.growthclub.storage;

import com.growthclub.common.ApiException;
import com.growthclub.mapper.FileMapper;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class MemberFileAccessTest {
  final FileMapper files=mock(FileMapper.class);
  final StorageService storage=mock(StorageService.class);
  final FileController controller=new FileController(storage,files);
  @BeforeEach void setup(){SecurityContextHolder.clearContext();when(files.findByAccessKey("key")).thenReturn(Map.of("id",9L,"ownerUserId","member","visibility","public","contentType","image/png"));when(storage.load(anyMap())).thenReturn(new ByteArrayResource(new byte[]{1}));}
  @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
  @Test void knowingLegacyPublicKeyDoesNotGiveAnonymousAccess(){assertThrows(ApiException.class,()->controller.publicFile("key"));verify(storage,never()).load(anyMap());}
  @Test void authenticatedMembersKeepTheirExistingImageRouteWithoutSharedCaching(){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("member","member","member","Member"),null,List.of()));assertEquals("private, no-store",controller.publicFile("key").getHeaders().getCacheControl());}
  @Test void visualThemeAssetsRemainUsableForPublicBrowsing(){when(files.countThemeImage(9)).thenReturn(1);assertEquals(200,controller.publicFile("key").getStatusCode().value());}
  @Test void dedicatedDraftImageCannotBeReadThroughLegacyPublicRoute(){when(files.findByAccessKey("key")).thenReturn(Map.of("id",9L,"ownerUserId","public-content","visibility","private","contentType","image/png"));assertThrows(ApiException.class,()->controller.publicFile("key"));}
}
