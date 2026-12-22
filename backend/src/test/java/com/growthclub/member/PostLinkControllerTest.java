package com.growthclub.member;

import com.growthclub.auth.WeChatClient;
import com.growthclub.common.ApiException;
import com.growthclub.service.*;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PostLinkControllerTest {
  final MemberService member=mock(MemberService.class);
  final WeChatClient wechat=mock(WeChatClient.class);
  final MemberController controller=new MemberController(member,mock(MemberExperienceService.class),mock(AdminService.class),wechat);
  @Test void privateOrInvisiblePostsNeverGenerateExternalLinks(){
    when(member.postById(1)).thenReturn(Map.of("private",true));
    assertThrows(ApiException.class,()->controller.postLink(1,new MemberController.PostLinkRequest("trial")));
    when(member.postById(2)).thenThrow(ApiException.notFound("not_found","not found"));
    assertThrows(ApiException.class,()->controller.postLink(2,new MemberController.PostLinkRequest("trial")));verifyNoInteractions(wechat);
  }
  @Test void publicLinksStillRequireAnAuthorizedPostLookup(){
    when(member.postById(3)).thenReturn(Map.of("private",false));when(wechat.getPostLink(3,"trial")).thenReturn("https://wxaurl.cn/fixture");
    assertEquals("https://wxaurl.cn/fixture",controller.postLink(3,new MemberController.PostLinkRequest("trial")).data().get("url"));verify(member).postById(3);
  }
}
