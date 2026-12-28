const test = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
const path = require('node:path');
function environment(selected, version) {
  const module = { exports: {} };
  const wx = version === undefined ? {} : { getAccountInfoSync: () => ({miniProgram: {envVersion: version}}) };
  const source = fs.readFileSync(path.join(__dirname, '../../miniprogram/config/env.js'), 'utf8')
    .replace(/^const CURRENT_ENV = '[^']+';/m, "const CURRENT_ENV = '" + selected + "';");
  vm.runInNewContext(source, {module, wx});
  return module.exports.currentBaseUrl();
}
test('explicit environment applies to develop, trial, release and missing metadata', () => {
  for (const [selected, expected] of [['test', 'https://growth-club.940819.xyz/api'], ['prod', 'https://zgqzczh.com/api']]) {
    for (const version of ['develop', 'trial', 'release', 'unexpected', undefined]) {
      assert.equal(environment(selected, version), expected);
    }
  }
});
