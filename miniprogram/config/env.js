// Public (non-secret) mini program configuration.
// AppID lives in project.config.json / project.private.config.json (WeChat DevTools).
// The backend API origin must be an HTTPS domain allowlisted in the WeChat console.
const ENV = {
  // 开发及体验版保持测试环境；只有微信 release 包使用生产环境。
  baseUrl: 'https://growth-club.940819.xyz/api',
  prodBaseUrl: 'https://zgqzczh.com/api'
};
function currentBaseUrl() {
  try {
    const info = wx.getAccountInfoSync();
    if (info && info.miniProgram && info.miniProgram.envVersion === 'release') return ENV.prodBaseUrl;
  } catch (_) {
    // Older developer tools and local tests have no account information.
  }
  return ENV.baseUrl;
}
module.exports = { ENV, currentBaseUrl };
