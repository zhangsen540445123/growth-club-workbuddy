// Public (non-secret) mini program configuration.
// AppID lives in project.config.json / project.private.config.json (WeChat DevTools).
// The backend API origin must be an HTTPS domain allowlisted in the WeChat console.
// Selected explicitly before committing/building; WeChat package type does not override it.
const CURRENT_ENV = 'prod';
const ENV_CONFIG = {
  test: { origin: 'https://growth-club.940819.xyz' },
  prod: { origin: 'https://zgqzczh.com' }
};
const selected = ENV_CONFIG[CURRENT_ENV];
if (!selected) throw new Error('Unknown mini program environment: ' + CURRENT_ENV);
const ENV = { baseUrl: selected.origin + '/api' };
function currentBaseUrl() { return ENV.baseUrl; }
module.exports = { CURRENT_ENV, ENV_CONFIG, ENV, currentBaseUrl };
