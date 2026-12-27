package com.growthclub.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.growthclub.common.ApiException;
import com.growthclub.common.JsonSupport;
import com.growthclub.mapper.FileMapper;
import com.growthclub.mapper.MemberMapper;
import com.growthclub.security.AuthPrincipal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LetterArchiveTest {
  @AfterEach void logout(){SecurityContextHolder.clearContext();}
  private MemberService service(MemberMapper mapper,FileMapper files,GrowthService growth){
    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(new AuthPrincipal("alice","member","member","Alice"),null,List.of()));
    when(mapper.countActiveProfile("alice")).thenReturn(1);
    return new MemberService(mapper,null,growth,null,files,null,new JsonSupport(new ObjectMapper()));
  }
  @Test void savesBothFieldsTogetherAndPreservesBothRewardKinds(){
    var mapper=mock(MemberMapper.class);var files=mock(FileMapper.class);var growth=mock(GrowthService.class);var service=service(mapper,files,growth);
    when(files.findByPath("my-image")).thenReturn(Map.of("ownerUserId","alice","kind","image"));
    when(growth.award("alice","letter","archive")).thenReturn(Map.of("points",3,"fresh",true,"badges",List.of("letter-badge")));
    when(growth.award("alice","vision","archive")).thenReturn(Map.of("points",2,"fresh",true,"badges",List.of("letter-badge"),"boxes",List.of("box")));
    var result=service.saveLetterArchive("Future me","my-image");
    verify(mapper).setLetterArchive("alice","Future me","my-image");verify(mapper,never()).setArchive(anyString(),anyString(),any());
    assertEquals(5,result.get("points"));assertEquals(List.of("letter-badge"),result.get("badges"));assertEquals(List.of("box"),result.get("boxes"));
    assertEquals("Future me",result.get("letter"));assertEquals("my-image",result.get("vision"));
  }
  @Test void rejectsMissingForeignOrNonImageFilesBeforeWriting(){
    var mapper=mock(MemberMapper.class);var files=mock(FileMapper.class);var growth=mock(GrowthService.class);var service=service(mapper,files,growth);
    when(files.findByPath("foreign")).thenReturn(Map.of("ownerUserId","bob","kind","image"));
    when(files.findByPath("video")).thenReturn(Map.of("ownerUserId","alice","kind","video"));
    for(String path:List.of("missing","foreign","video"))assertThrows(ApiException.class,()->service.saveLetterArchive("Letter",path));
    assertThrows(ApiException.class,()->service.saveLetterArchive(null,""));assertThrows(ApiException.class,()->service.saveLetterArchive("Letter",null));
    verify(mapper,never()).setLetterArchive(any(),any(),any());verifyNoInteractions(growth);
  }
  @Test void allowsTextOnlyImageOnlyAndExplicitRemovalWithoutEmptyRewards(){
    var mapper=mock(MemberMapper.class);var files=mock(FileMapper.class);var growth=mock(GrowthService.class);var service=service(mapper,files,growth);
    when(growth.award(anyString(),anyString(),anyString())).thenReturn(Map.of());
    service.saveLetterArchive("Text only","");verify(growth).award("alice","letter","archive");verify(growth,never()).award("alice","vision","archive");
    clearInvocations(growth);
    when(files.findByPath("image")).thenReturn(Map.of("ownerUserId","alice","kind","image"));
    service.saveLetterArchive("","image");verify(growth).award("alice","vision","archive");verify(growth,never()).award("alice","letter","archive");
    clearInvocations(growth);service.saveLetterArchive("","");verifyNoInteractions(growth);verify(mapper).setLetterArchive("alice","","");
  }
}
