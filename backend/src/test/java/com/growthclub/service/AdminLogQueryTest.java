package com.growthclub.service;

import com.growthclub.common.ApiException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDateTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdminLogQueryTest {
  @Test void allFiltersAreBoundBeforePaginationWithInclusiveEndDate() {
    var jdbc=mock(JdbcTemplate.class);
    when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
    var admin=new AdminService(null,null,null,mock(MemberService.class),null,null,null,jdbc,null);
    var result=admin.logs(1,50,"save","Needle","Historical","2025-01-01","2025-01-01");
    assertEquals(1,result.get("total"));
    var sql=ArgumentCaptor.forClass(String.class);
    var args=ArgumentCaptor.forClass(Object[].class);
    verify(jdbc).queryForList(sql.capture(),args.capture());
    assertTrue(sql.getValue().contains("CAST(detail AS CHAR) LIKE ?"));
    assertTrue(sql.getValue().contains("created_at<?"));
    assertEquals(List.of("%save%","%Historical%","%Needle%","%Needle%","%Needle%",LocalDateTime.of(2025,1,1,0,0),LocalDateTime.of(2025,1,2,0,0)),List.of(args.getValue()));
    assertThrows(ApiException.class,()->admin.logs(1,50,null,null,null,"invalid",null));
  }
}
