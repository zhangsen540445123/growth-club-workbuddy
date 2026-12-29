package com.growthclub.publiccontent;

import com.growthclub.common.*;
import com.growthclub.mapper.FileMapper;
import com.growthclub.mapper.PublicContentMapper;
import com.growthclub.security.AuthPrincipal;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"app.admin.password="})
@EnabledIfEnvironmentVariable(named="GCW_PARITY_DB_URL",matches=".+")
@Transactional
class PublicContentIntegrationTest {
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry registry){
    String url=System.getenv("GCW_PARITY_DB_URL");
    if(!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/gcw_parity(?:\\?.*)?"))
      throw new IllegalArgumentException("Requires isolated local gcw_parity database");
    registry.add("spring.datasource.url",()->url);registry.add("spring.datasource.username",()->"gcw_test");registry.add("spring.datasource.password",()->"gcw_test_only");
  }
  @Autowired PublicContentService service;
  @Autowired PublicContentMapper mapper;
  @Autowired FileMapper files;
  @Autowired JdbcTemplate jdbc;
  String marker;

  @BeforeEach void setup(){marker="public-fixture-"+UUID.randomUUID();login("admin");}
  @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
  void login(String role){SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("1","admin",role,"Fixture"),null,List.of()));}
  Map<String,Object> document(String type,String title){return Maps.map("type",type,"title",marker+title,"summary","Full public summary","sort",5,"coverImageId",null,"blocks",List.of(Map.of("type","text","text","Complete public body")));}
  long id(Map<String,Object> doc){return Maps.longValue(doc.get("id"));}
  int revision(Map<String,Object> doc){return Maps.integer(doc.get("revision"),0);}
  Map<String,Object> publish(Map<String,Object> doc){return service.publish(id(doc),doc.get("revision"),true);}
  long image(String owner,String visibility){
    var file=Maps.map("ownerUserId",owner,"kind","image","originalName","fixture.png","contentType","image/png","sizeBytes",1,"storagePath",marker+UUID.randomUUID(),"accessKey",UUID.randomUUID().toString().replace("-",""),"visibility",visibility,"blobId",null);
    files.insert(file);var image=Maps.map("fileId",file.get("id"));mapper.insertImage(image);return Maps.longValue(image.get("id"));
  }

  @Test void migrationAndRealMapperKeepDraftSearchAndPublicationSeparate(){
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE version='14' AND success=1",Integer.class));
    var course=service.save(null,document("course","course"));assertEquals(0L,service.list(false,null,marker,1,20).get("total"));
    var live=publish(course);publish(service.save(null,document("qa","question")));
    var changed=document("course","draft-only");changed.put("revision",live.get("revision"));service.save(id(course),changed);
    assertEquals(marker+"course",service.detail(id(course),false).get("title"));assertEquals(0L,service.list(false,null,marker+"draft-only",1,20).get("total"));
    var first=service.list(false,null,marker,1,1);assertEquals(2L,first.get("total"));assertEquals(true,first.get("hasMore"));assertEquals(false,service.list(false,null,marker,2,1).get("hasMore"));
    assertEquals(1L,service.list(false,"course",marker,1,20).get("total"));
    assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM gcw_audit_logs WHERE target_table='gcw_public_contents' AND target_id=?",Integer.class,String.valueOf(id(course)))>=3);
  }

  @Test void imageReferencesFollowPublishedSnapshotAndDisappearOnUnpublish(){
    long first=image("public-content","private"),second=image("public-content","private");
    var input=document("course","images");input.put("coverImageId",first);var live=publish(service.save(null,input));
    input.put("coverImageId",second);input.put("revision",live.get("revision"));var draft=service.save(id(live),input);
    SecurityContextHolder.clearContext();assertNotNull(service.image(first,id(live)));assertThrows(ApiException.class,()->service.image(second,id(live)));
    login("admin");var published=publish(draft);assertThrows(ApiException.class,()->service.image(first,id(live)));assertNotNull(service.image(second,id(live)));
    service.publish(id(live),published.get("revision"),false);SecurityContextHolder.clearContext();
    assertEquals(404,assertThrows(ApiException.class,()->service.detail(id(live),false)).getStatus());assertThrows(ApiException.class,()->service.image(second,id(live)));
  }

  @Test void staleRevisionsCannotOverwriteOrUnpublishAndMemberImagesCannotBeBorrowed(){
    var draft=service.save(null,document("qa","concurrent"));var live=publish(draft);
    assertEquals(409,assertThrows(ApiException.class,()->service.publish(id(draft),draft.get("revision"),false)).getStatus());
    var input=document("qa","new");input.put("revision",draft.get("revision"));assertEquals(409,assertThrows(ApiException.class,()->service.save(id(draft),input)).getStatus());
    input.put("revision",live.get("revision"));input.put("coverImageId",image("member","public"));assertThrows(ApiException.class,()->service.save(id(draft),input));
    assertEquals(marker+"concurrent",service.detail(id(draft),false).get("title"));
  }

  @Test void defaultOperatorCanManageWhileAssistantCannotReadDraftsOrImages(){
    login("operator");var draft=service.save(null,document("course","permissions"));long image=image("public-content","private");
    login("assistant");assertEquals(403,assertThrows(ApiException.class,()->service.detail(id(draft),true)).getStatus());assertThrows(ApiException.class,()->service.image(image,null));
    SecurityContextHolder.clearContext();assertEquals(404,assertThrows(ApiException.class,()->service.detail(id(draft),false)).getStatus());
  }

  void initializeDefaults(){new ResourceDatabasePopulator(new ClassPathResource("db/migration/V15__default_public_contents.sql")).execute(Objects.requireNonNull(jdbc.getDataSource()));}

  @Test void emptyPublicLibraryGetsSixCompletePublishedDefaultsOnlyOnce(){
    jdbc.update("DELETE FROM gcw_public_content_images");jdbc.update("DELETE FROM gcw_public_contents");
    initializeDefaults();
    assertEquals(3L,service.list(false,"course",null,1,20).get("total"));
    assertEquals(3L,service.list(false,"qa",null,1,20).get("total"));
    var ids=jdbc.queryForList("SELECT id FROM gcw_public_contents ORDER BY id",Long.class);
    for(long id:ids){
      var content=service.detail(id,false);
      assertNotNull(content.get("publishedAt"));
      assertEquals(Set.of(),PublicContentService.imageIds(content));
      var blocks=(List<?>)content.get("blocks");
      assertTrue(blocks.size()>=4);
      int length=0;
      for(Object block:blocks){var text=(Map<?,?>)block;assertEquals("text",text.get("type"));length+=Maps.text(text.get("text")).length();}
      assertTrue(length>=300,"Defaults must contain a complete readable article");
      assertEquals(2,service.detail(id,true).get("revision"));
      assertEquals(content.get("title"),((Map<?,?>)service.detail(id,true).get("publishedSnapshot")).get("title"));
    }
    initializeDefaults();
    assertEquals(ids,jdbc.queryForList("SELECT id FROM gcw_public_contents ORDER BY id",Long.class));
    var first=service.detail(ids.getFirst(),true);
    service.publish(ids.getFirst(),first.get("revision"),false);
    initializeDefaults();
    assertEquals(5L,service.list(false,null,null,1,20).get("total"));
    assertEquals(404,assertThrows(ApiException.class,()->service.detail(ids.getFirst(),false)).getStatus());
  }

  @Test void defaultInitializationLeavesAnExistingOperatorsLibraryUntouched(){
    var own=publish(service.save(null,document("course","operator-content")));
    var changed=document("course","operator-draft");changed.put("revision",own.get("revision"));
    var draft=service.save(id(own),changed);
    var before=jdbc.queryForList("SELECT id,draft,published,revision FROM gcw_public_contents ORDER BY id");
    initializeDefaults();
    assertEquals(before,jdbc.queryForList("SELECT id,draft,published,revision FROM gcw_public_contents ORDER BY id"));
    assertEquals(draft.get("title"),service.detail(id(own),true).get("title"));
    assertEquals(own.get("title"),service.detail(id(own),false).get("title"));
  }
}
