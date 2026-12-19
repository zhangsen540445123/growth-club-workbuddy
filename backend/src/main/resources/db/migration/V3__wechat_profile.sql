-- 保存微信登录授权时获取的资料，待手机号认领后再同步到会员档案。
ALTER TABLE gcw_wechat_identities
  ADD COLUMN nickname VARCHAR(128) NULL AFTER unionid,
  ADD COLUMN avatar_url VARCHAR(1024) NULL AFTER nickname;
