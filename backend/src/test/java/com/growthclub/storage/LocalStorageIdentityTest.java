package com.growthclub.storage;

import com.growthclub.common.*;
import com.growthclub.config.AppProperties;
import com.growthclub.mapper.FileMapper;
import com.growthclub.media.*;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class LocalStorageIdentityTest {
  @TempDir Path root;
  final FileMapper files=mock(FileMapper.class);
  final SharedBlobStore blobs=mock(SharedBlobStore.class);
  LocalStorageService storage;
  @BeforeEach @SuppressWarnings("unchecked") void setup(){
    var props=new AppProperties(null,null,null,new AppProperties.Storage("local",root.toString(),"https://example.test/api",2097152,104857600),null);
    storage=new LocalStorageService(props,files,blobs,new StorageLocations(props,new MediaProperties()));
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("operator-member","member","operator","Operator"),null,List.of()));
    when(blobs.publish(any(),anyString(),anyLong(),anyString(),any(),any())).thenAnswer(i->((Function<Map<String,Object>,Object>)i.getArgument(5)).apply(Map.of("id",1L)));
    when(files.insert(anyMap())).thenAnswer(i->{((Map<String,Object>)i.getArgument(0)).put("id",2L);return 1;});
  }
  @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
  @Test void desktopUploadPersistsNormalizedImageMetadata(){
    when(files.lockActiveOwner("operator-member")).thenReturn("operator-member");
    var result=storage.store("operator-member",new MockMultipartFile("file","键盘上的理想人生.png","application/octet-stream",UploadTypesTest.png()),"private");
    assertEquals("image/png",result.get("contentType"));assertEquals("image",result.get("kind"));
    verify(files).insert(argThat(row->"image/png".equals(row.get("contentType"))&&"image".equals(row.get("kind"))));
  }
  @Test void serviceManagedCollectionStillChecksTheActualMemberActor(){
    when(files.lockActiveOwner("operator-member")).thenReturn("operator-member");
    storage.store("public-content",new MockMultipartFile("file","image.png","image/png",new byte[]{1}),"private");
    verify(files).lockActiveOwner("operator-member");verify(files,never()).lockActiveOwner("public-content");
    verify(files).insert(argThat(row->"public-content".equals(row.get("ownerUserId"))&&"private".equals(row.get("visibility"))));
  }
  @Test void deactivatedMemberCannotUploadIntoAServiceManagedCollection(){
    assertEquals(403,assertThrows(ApiException.class,()->storage.store("public-content",new MockMultipartFile("file","image.png","image/png",new byte[]{1}),"private")).getStatus());
    verify(files,never()).insert(anyMap());
  }
}
