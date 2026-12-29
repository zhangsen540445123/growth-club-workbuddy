package com.growthclub.publiccontent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.*;
import com.growthclub.mapper.*;
import com.growthclub.service.*;
import com.growthclub.storage.StorageService;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class PublicContentServiceTest {
  final PublicContentMapper mapper=mock(PublicContentMapper.class);
  final FileMapper files=mock(FileMapper.class);
  final MemberService members=mock(MemberService.class);
  final AuditService audit=mock(AuditService.class);
  final StorageService storage=mock(StorageService.class);
  final JsonSupport json=new JsonSupport(new ObjectMapper());
  final PublicContentService service=new PublicContentService(mapper,files,storage,members,audit,json);
  final Map<String,Object> row=new LinkedHashMap<>();
  Map<String,Object> doc(String title){return Maps.map("title",title,"summary","Summary","sort",3,"coverImageId",null,"blocks",List.of(Map.of("type","text","text","Full text")));}
  @BeforeEach void setup(){
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("1","admin","admin","Admin"),null,List.of()));
    row.putAll(Maps.map("id",7L,"type","course","draft",json.write(doc("Draft")),"published",json.write(doc("Live")),"revision",2));
    when(mapper.find(7)).thenAnswer(i->new LinkedHashMap<>(row));
    when(mapper.lock(7)).thenAnswer(i->new LinkedHashMap<>(row));
    when(mapper.save(eq(7L),anyInt(),anyString())).thenAnswer(i->{row.put("draft",i.getArgument(2));row.put("revision",((Number)row.get("revision")).intValue()+1);return 1;});
    when(mapper.publish(eq(7L),anyString(),anyString(),anyInt())).thenAnswer(i->{row.put("published",row.get("draft"));row.put("revision",((Number)row.get("revision")).intValue()+1);return 1;});
    when(mapper.unpublish(7)).thenAnswer(i->{row.put("published",null);row.put("revision",((Number)row.get("revision")).intValue()+1);return 1;});
  }
  @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
  @Test void anonymousDetailAndSearchNeverExposeDraftOrAdministrativeMetadata(){
    var detail=service.detail(7,false);assertEquals("Live",detail.get("title"));assertFalse(detail.containsKey("draft"));assertFalse(detail.containsKey("revision"));assertFalse(detail.containsKey("publishedSnapshot"));
    when(mapper.list(false,null,"find",20,0)).thenReturn(List.of(row));when(mapper.count(false,null,"find")).thenReturn(1L);
    var list=service.list(false,null,"find",1,20);var item=(Map<?,?>)((List<?>)list.get("items")).getFirst();
    assertEquals("Live",item.get("title"));assertFalse(item.containsKey("blocks"));verify(members,never()).requirePermission(anyString());
  }
  @Test void draftEditDoesNotChangeLiveSnapshotUntilExplicitPublication(){
    var input=doc("Next");input.put("type","course");input.put("revision",2);
    var saved=service.save(7L,input);assertEquals(3,saved.get("revision"));assertEquals("Live",service.detail(7,false).get("title"));
    service.publish(7,3,true);assertEquals("Next",service.detail(7,false).get("title"));
    verify(audit).logRequired(eq("1"),eq("Admin"),eq("publish_public_content"),eq("gcw_public_contents"),eq("7"),isNull());
  }
  @Test void staleEditorCannotSavePublishOrUnpublish(){
    var input=doc("stale");input.put("type","course");input.put("revision",1);
    assertEquals(409,assertThrows(ApiException.class,()->service.save(7L,input)).getStatus());
    assertEquals(409,assertThrows(ApiException.class,()->service.publish(7,1,true)).getStatus());
    assertEquals(409,assertThrows(ApiException.class,()->service.publish(7,1,false)).getStatus());
    verify(mapper,never()).save(anyLong(),anyInt(),anyString());verify(mapper,never()).clearRefs(anyLong(),anyString());
  }
  @Test void unpublishRemovesAnonymousDetailAndImageAccess(){
    service.publish(7,2,false);assertEquals(404,assertThrows(ApiException.class,()->service.detail(7,false)).getStatus());
    assertEquals(404,assertThrows(ApiException.class,()->service.image(9,7L)).getStatus());verify(mapper).clearRefs(7,"published");
  }
  @Test void onlyDedicatedImagesCanBeAttachedAndDraftCannotBorrowMemberAttachments(){
    var input=doc("bad");input.put("type","course");input.put("revision",2);input.put("coverImageId",9L);
    assertThrows(ApiException.class,()->service.save(7L,input));
    when(mapper.imageFile(9)).thenReturn(12L);when(files.findById(12)).thenReturn(Map.of("ownerUserId","member","visibility","public","kind","image"));
    assertThrows(ApiException.class,()->service.save(7L,input));
    when(files.findById(12)).thenReturn(Map.of("ownerUserId","public-content","visibility","private","kind","image"));
    service.save(7L,input);verify(mapper).addRef(7,9,"draft");
    assertThrows(ApiException.class,()->service.image(9,7L));
    when(mapper.publishedImage(7,9)).thenReturn(1);assertNotNull(service.image(9,7L));
  }
  @Test void permissionChecksCoverManagementAndImagePreview(){
    doThrow(ApiException.forbidden("forbidden","Denied")).when(members).requirePermission("manage_public_content");
    assertThrows(ApiException.class,()->service.detail(7,true));
    assertThrows(ApiException.class,()->service.list(true,null,null,1,20));
    assertThrows(ApiException.class,()->service.save(7L,Map.of()));
    assertThrows(ApiException.class,()->service.publish(7,2,true));
    assertThrows(ApiException.class,()->service.image(9,null));
    assertThrows(ApiException.class,()->service.upload(new MockMultipartFile("file","image.png","image/png",new byte[]{1})));
  }
  @Test void blocksAreStructuredAndVideosAndHtmlAreRejected(){
    var input=doc("bad");input.put("type","course");input.put("revision",2);
    for(String type:List.of("html","video","script")){input.put("blocks",List.of(Map.of("type",type,"text","payload")));assertThrows(ApiException.class,()->service.save(7L,input));}
    input.put("blocks",List.of());service.save(7L,input);assertThrows(ApiException.class,()->service.publish(7,3,true));
    assertThrows(ApiException.class,()->service.upload(new MockMultipartFile("file","video.mp4","video/mp4",new byte[]{1})));
  }
}
