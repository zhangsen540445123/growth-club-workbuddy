package com.growthclub.publiccontent;

import com.growthclub.mapper.PublicContentMapper;
import com.growthclub.common.Maps;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PublicContentMapperTest {
  @Test void mybatisParsesEveryNewStatementAndPublicQueryAlwaysRequiresPublishedSnapshot(){
    var config=new Configuration();config.addMapper(PublicContentMapper.class);
    var statement=config.getMappedStatement(PublicContentMapper.class.getName()+".list");
    for(String type:new String[]{null,"course","qa"}){
      String sql=statement.getBoundSql(Maps.map("admin",false,"type",type,"q","needle","size",20,"offset",0)).getSql();
      assertTrue(sql.contains("published IS NOT NULL"));assertFalse(sql.contains("gcw_posts"));assertFalse(sql.contains("gcw_courses"));assertFalse(sql.contains("needle"));
    }
    String admin=statement.getBoundSql(Maps.map("admin",true,"type",null,"q",null,"size",20,"offset",0)).getSql();assertFalse(admin.contains("published IS NOT NULL"));
  }
}
