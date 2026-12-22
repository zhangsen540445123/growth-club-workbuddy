package com.growthclub.common;

import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class MembershipLabelsTest {
  @Test void tiersCoverAllBoundariesAndFounderOverride(){
    assertEquals("founder",MembershipLabels.tier(2020,2026).get("key"));
    assertEquals("new",MembershipLabels.tier(2026,2026).get("key"));
    assertEquals("returning",MembershipLabels.tier(2025,2026).get("key"));
    assertEquals("returning",MembershipLabels.tier(2022,2026).get("key"));
    assertEquals("iron",MembershipLabels.tier(2021,2026).get("key"));
    assertEquals("honor",MembershipLabels.tier(2019,2026).get("key"));
    assertEquals("萌新会员",MembershipLabels.tier(null,2026).get("label"));
    assertEquals(1,MembershipLabels.tier(2027,2026).get("years"));
  }
  @Test void onlyStaffUseCustomPublicLabels(){
    assertEquals("陪伴教练",MembershipLabels.displayTag(Map.of("role","assistant","customTag","陪伴教练")));
    assertEquals("运营",MembershipLabels.displayTag(Map.of("role","operator","customTag"," ")));
    assertEquals("创始会员",MembershipLabels.displayTag(Map.of("role","member","joinedYear",2020,"customTag","Ignored")));
    assertThrows(ApiException.class,()->MembershipLabels.customTag("a".repeat(25)));
  }
}
