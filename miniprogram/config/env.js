// Public (non-secret) mini program configuration.
// AppID lives in project.config.json / project.private.config.json (WeChat DevTools).
// The backend API origin must be an HTTPS domain allowlisted in the WeChat console.
const ENV = {
  // Development fallback: wechat devtools "不校验合法域名" can hit localhost directly.
  baseUrl: 'http://localhost:41000/api',
  // Production: replace with the independent public domain, e.g. https://growth.example.com/api
  prodBaseUrl: 'https://growth-club.example.com/api',
  mockLogin: true
};
function currentBaseUrl() {
  try {
    const account = wx.getAccountInfoSync();
    const envVersion = account && account.miniProgram && account.miniProgram.envVersion;
    return envVersion === 'release' ? ENV.prodBaseUrl : ENV.baseUrl;
  } catch (e) { return ENV.baseUrl; }
}
module.exports = { ENV, currentBaseUrl };
