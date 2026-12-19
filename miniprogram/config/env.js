// Public (non-secret) mini program configuration.
// AppID lives in project.config.json / project.private.config.json (WeChat DevTools).
// The backend API origin must be an HTTPS domain allowlisted in the WeChat console.
const ENV = {
  // 开发/体验/线上当前都访问测试环境后端；后端不在本地部署。
  baseUrl: 'https://growth-club.940819.xyz/api',
  // 正式上线后替换为独立正式域名 + /api，并同步微信公众平台 request 合法域名。
  prodBaseUrl: 'https://growth-club.940819.xyz/api'
};
function currentBaseUrl() {
  return ENV.prodBaseUrl || ENV.baseUrl;
}
module.exports = { ENV, currentBaseUrl };
