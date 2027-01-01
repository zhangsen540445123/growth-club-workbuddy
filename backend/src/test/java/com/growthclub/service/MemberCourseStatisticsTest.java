package com.growthclub.service;

import com.growthclub.common.Maps;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MemberCourseStatisticsTest {
  @Test void keepsActualSubmissionCountsSeparateFromTemplateCountsAndLearning(){
    var member=mock(MemberService.class);
    when(member.currentUserId()).thenReturn("fixture");
    var jdbc=mock(JdbcTemplate.class);
    List<Map<String,Object>> rows=List.of(
      Maps.map("id",7,"tasks",0L,"assignmentCount",12L,"featuredAssignmentCount",3L,"doneTasks",1L,"learned",0,"videoCompleted",1),
      Maps.map("id",8,"tasks",3L,"assignmentCount",0L,"featuredAssignmentCount",0L,"doneTasks",0L,"learned",1,"videoCompleted",1)
    );
    when(jdbc.queryForList(anyString(),eq("fixture"),eq("fixture"),eq("fixture"))).thenReturn(rows);
    var service=new MemberExperienceService(member,jdbc,mock(AuditService.class));
    var stats=service.courseStats();
    assertEquals(2,stats.get("total"));
    assertEquals(2L,stats.get("learned"));
    assertEquals(1L,stats.get("doneTasks"));
    assertEquals(3L,stats.get("tasks"));
    assertSame(rows,stats.get("courses"));
    assertEquals(12L,rows.getFirst().get("assignmentCount"));
    assertEquals(3L,rows.getFirst().get("featuredAssignmentCount"));
    assertEquals(true,rows.getFirst().get("videoCompleted"));
    assertNull(stats.get("lastTitle"));
  }
}
