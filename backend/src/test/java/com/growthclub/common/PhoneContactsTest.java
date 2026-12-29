package com.growthclub.common;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class PhoneContactsTest {
  @Test void normalizesCountryPrefixSpacesAndHyphens() {
    for(String phone:List.of("13900009501","+86 139-0000-9501","8613900009501","0086 139 0000 9501"," 139\t0000 9501 "))
      assertEquals("13900009501",PhoneContacts.validate(phone,true));
    assertEquals("",PhoneContacts.validate(null,false));
    assertThrows(ApiException.class,()->PhoneContacts.validate("139x0009501",true));
    assertThrows(ApiException.class,()->PhoneContacts.validate(null,true));
  }
  @Test void excludesOwnBoundAndRevokedInvitesWithoutReleasingThePhoneToOthers() {
    for(String status:List.of("bound","revoked")) {
      var own=Map.<String,Object>of("id",1L,"contact","+86 13900009501","status",status,"boundUserId","self");
      var registry=new PhoneContacts.Registry(List.of(Map.of("userId","self","contact","13900009501")),List.of(own));
      assertNull(registry.owner("13900009501","self",null));
      assertDoesNotThrow(()->registry.requireAvailable("13900009501","self",null));
      assertNotNull(registry.owner("13900009501","other",null));
      assertNotNull(registry.owner("13900009501",null,null));
    }
  }
  @Test void stillRejectsUnboundRevokedAndPendingInvites() {
    for(var invite:List.of(
        Map.<String,Object>of("id",2L,"contact","13900009501","status","revoked"),
        Map.<String,Object>of("id",3L,"contact","13900009501","status","revoked","boundUserId","other"),
        Map.<String,Object>of("id",4L,"contact","13900009501","status","pending","boundUserId","self"))) {
      var registry=new PhoneContacts.Registry(List.of(),List.of(invite));
      assertNotNull(registry.owner("13900009501","self",null));
      assertEquals("duplicate_contact_phone",assertThrows(ApiException.class,()->registry.requireAvailable("13900009501","self",null)).getErrorCode());
    }
  }
  @Test void ownHistoryDoesNotHideAnotherProfileOrRosterConflict() {
    var own=Map.<String,Object>of("id",1L,"contact","13900009501","status","revoked","boundUserId","self");
    var other=Map.<String,Object>of("id",2L,"contact","13900009501","status","pending");
    var rosterConflict=new PhoneContacts.Registry(List.of(),List.of(own,other));
    assertSame(other,rosterConflict.owner("13900009501","self",null));
    var profile=Map.<String,Object>of("userId","other","contact","13900009501");
    var profileConflict=new PhoneContacts.Registry(List.of(profile),List.of(own));
    assertSame(profile,profileConflict.owner("13900009501","self",null));
  }
}
