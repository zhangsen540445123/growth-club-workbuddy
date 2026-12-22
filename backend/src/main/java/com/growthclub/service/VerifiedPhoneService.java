package com.growthclub.service;

import com.growthclub.common.*;
import com.growthclub.mapper.IdentityMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VerifiedPhoneService {
  private final IdentityMapper identities;
  private final JdbcTemplate jdbc;
  public VerifiedPhoneService(IdentityMapper identities,JdbcTemplate jdbc){this.identities=identities;this.jdbc=jdbc;}

  // Keep successful WeChat verification even when roster claiming is rejected later.
  @Transactional(propagation=Propagation.REQUIRES_NEW)
  public void remember(String openid,String phone){
    phone=PhoneContacts.validate(phone,true);
    identities.lockIdentityChanges();
    if(identities.lockWechatIdentity(openid)==null)throw ApiException.unauthorized("login_required","微信身份不存在，请重新登录。");
    jdbc.update("DELETE FROM gcw_verified_phone_identities WHERE phone=? OR openid=?",phone,openid);
    jdbc.update("INSERT INTO gcw_verified_phone_identities(phone,openid,verified_at) VALUES(?,?,NOW(3))",phone,openid);
  }
}
