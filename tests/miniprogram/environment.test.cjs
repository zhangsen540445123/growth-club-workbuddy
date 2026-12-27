const test = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
const path = require('node:path');
function environment(version) {
  const module = { exports: {} };
  const wx = version === undefined ? {} : { getAccountInfoSync: () => ({miniProgram: {envVersion: version}}) };
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../../miniprogram/config/env.js'), 'utf8'), {module, wx});
  return module.exports.currentBaseUrl();
}
test('release uses production; develop, trial and missing metadata stay on test', () => {
  assert.equal(environment('release'), 'https://zgqzczh.com/api');
  for (const version of ['develop', 'trial', 'unexpected', undefined]) {
    assert.equal(environment(version), 'https://growth-club.940819.xyz/api');
  }
});
