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
  @Test void excludesOnlyOwnBoundInviteAndIncludesRevokedRows() {
    var own=Map.<String,Object>of("id",1L,"contact","+86 13900009501","status","bound","boundUserId","self");
    var registry=new PhoneContacts.Registry(List.of(Map.of("userId","self","contact","13900009501")),List.of(own));
    assertNull(registry.owner("13900009501","self",null));
    assertNotNull(registry.owner("13900009501","other",null));
    var revoked=new PhoneContacts.Registry(List.of(),List.of(Map.of("id",2L,"contact","13900009501","status","revoked")));
    assertNotNull(revoked.owner("13900009501","self",null));
  }
}
