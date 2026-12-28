const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const { spawnSync } = require('node:child_process');
const vm = require('node:vm');
const repo = path.resolve(__dirname, '../..');
const script = path.join(repo, 'scripts/switch-miniapp-env.cjs');
const tempBase = process.env.GCW_TEST_TMPDIR || (process.platform === 'win32' ? 'D:/ai-temp/growth-environment-switch' : path.join(os.tmpdir(), 'growth-environment-switch'));
const files = ['miniprogram/config/env.js', 'miniprogram/project.config.json', 'miniprogram/project.private.config.json',
  'backend/src/main/resources/application.yml', 'admin-web/vite.config.js', '.env'];

function write(root, file, content) {
  fs.mkdirSync(path.dirname(path.join(root, file)), { recursive: true });
  fs.writeFileSync(path.join(root, file), content);
}
function fixture(t) {
  fs.mkdirSync(tempBase, { recursive: true });
  const root = fs.mkdtempSync(path.join(tempBase, 'case with spaces '));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  for (const file of [...files.filter(file => file !== '.env' && !file.includes('.private.')),
    'scripts/switch-miniapp-env.cjs', 'switch-miniapp-env.bat', 'switch-miniapp-test.bat', 'switch-miniapp-prod.bat']) {
    write(root, file, fs.readFileSync(path.join(repo, file)));
  }
  write(root, files[2], JSON.stringify({ appid: 'existing-app-id', setting: { urlCheck: false, customSetting: true } }, null, 2));
  write(root, '.env', 'APP_BASE_URL=https://server-only.example\nMYSQL_PASSWORD=keep-this-test-value\n');
  return root;
}
function run(root, ...args) {
  return spawnSync(process.execPath, [script, '--root', root, ...args], { encoding: 'utf8', timeout: 10000 });
}
function success(result) { assert.equal(result.status, 0, result.stderr || result.stdout); }
function snapshot(root) {
  return Object.fromEntries(files.filter(file => fs.existsSync(path.join(root, file))).map(file => [file, fs.readFileSync(path.join(root, file), 'utf8')]));
}
function verify(root, environment) {
  success(run(root, environment, '--check'));
  const sandbox = { module: { exports: {} } };
  vm.runInNewContext(fs.readFileSync(path.join(root, files[0]), 'utf8'), sandbox);
  const config = sandbox.module.exports;
  assert.equal(config.CURRENT_ENV, environment);
  const origin = environment === 'test' ? 'https://growth-club.940819.xyz' : 'https://zgqzczh.com';
  assert.equal(config.currentBaseUrl(), origin + '/api');
  const yaml = fs.readFileSync(path.join(root, files[3]), 'utf8');
  assert.ok(yaml.includes('${APP_BASE_URL:' + origin + '}'));
  assert.ok(yaml.includes('${FILE_PUBLIC_BASE_URL:' + origin + '/api}'));
  assert.ok(fs.readFileSync(path.join(root, files[4]), 'utf8').includes("'" + origin + "'"));
  for (const file of files.slice(1, 3)) {
    if (fs.existsSync(path.join(root, file))) assert.equal(JSON.parse(fs.readFileSync(path.join(root, file))).setting.urlCheck, environment === 'prod');
  }
}

test('switch both environments consistently, preserve overrides and repeat without writes', t => {
  const root = fixture(t), original = snapshot(root);
  for (const environment of ['test', 'prod', 'test', 'prod']) {
    success(run(root, environment)); verify(root, environment);
    const first = snapshot(root);
    success(run(root, environment)); assert.deepEqual(snapshot(root), first);
    assert.equal(first['.env'], original['.env']);
    assert.equal(JSON.parse(first[files[2]]).setting.customSetting, true);
    assert.equal(JSON.parse(first[files[2]]).appid, 'existing-app-id');
  }
});
test('fresh checkout without private settings works', t => {
  const root = fixture(t);fs.unlinkSync(path.join(root, files[2]));fs.unlinkSync(path.join(root, '.env'));
  success(run(root, 'prod'));verify(root, 'prod');
  assert.equal(fs.existsSync(path.join(root, files[2])), false);
  assert.equal(fs.existsSync(path.join(root, '.env')), false);
});
test('check detects mixed settings without mutation', t => {
  const root = fixture(t);success(run(root, 'prod'));
  const before = snapshot(root);
  assert.equal(run(root, 'test', '--check').status, 1);
  assert.deepEqual(snapshot(root), before);
  write(root, files[4], before[files[4]].replace('https://zgqzczh.com', 'https://mismatch.example'));
  const mixed = snapshot(root);
  assert.equal(run(root, '--check').status, 1);
  assert.deepEqual(snapshot(root), mixed);
});
test('invalid JSON, missing files, duplicate markers and bad arguments do not partially switch', t => {
  for (const damage of [
    root => write(root, files[2], '{bad json'),
    root => fs.unlinkSync(path.join(root, files[4])),
    root => fs.appendFileSync(path.join(root, files[0]), "\nconst CURRENT_ENV = 'test';\n"),
    root => write(root, files[0], fs.readFileSync(path.join(root, files[0]), 'utf8').replace('https://zgqzczh.com', 'http://insecure.example'))
  ]) {
    const root = fixture(t);damage(root);const before = snapshot(root);
    assert.equal(run(root, 'prod').status, 1);assert.deepEqual(snapshot(root), before);
  }
  const root = fixture(t), before = snapshot(root);
  for (const args of [[], ['unknown'], ['prod', 'test'], ['--root']]) assert.equal(run(root, ...args).status, 1);
  assert.deepEqual(snapshot(root), before);
});
test('write failure restores previously changed files', t => {
  const root = fixture(t);
  success(run(root, 'test'));
  const before = snapshot(root);
  const preload = path.join(root, 'fail-write.cjs');
  fs.writeFileSync(preload, [
    "const fs = require('node:fs'); const original = fs.writeFileSync; let armed = true;",
    "fs.writeFileSync = function(file, ...args) { if (armed && String(file).endsWith('vite.config.js')) { armed = false; throw Error('Injected write failure'); } return original.call(this, file, ...args); };"
  ].join('\n'));
  const result = spawnSync(process.execPath, ['--require', preload, script, '--root', root, 'prod'], { encoding: 'utf8', timeout: 10000 });
  assert.equal(result.status, 1);assert.match(result.stderr, /Injected write failure/);
  assert.deepEqual(snapshot(root), before);
});
test('Windows wrappers locate the repository from another working directory', { skip: process.platform !== 'win32' }, t => {
  const root = fixture(t);
  function batch(name, ...args) {
    return spawnSync('cmd.exe', ['/d', '/c', 'call "' + path.join(root, name) + '" ' + args.join(' ')],
      { cwd: tempBase, encoding: 'utf8', timeout: 15000, windowsHide: true, windowsVerbatimArguments: true });
  }
  success(batch('switch-miniapp-prod.bat'));verify(root, 'prod');
  const before = snapshot(root);
  assert.equal(batch('switch-miniapp-test.bat', '--check').status, 1);
  assert.deepEqual(snapshot(root), before);
  success(batch('switch-miniapp-test.bat'));verify(root, 'test');
});

test('environment changes trigger both image groups and record the selected environment', () => {
  const workflow = fs.readFileSync(path.join(repo, '.github/workflows/publish-images.yml'), 'utf8');
  const push = workflow.split('  workflow_dispatch:')[0];
  const api = workflow.split('            api:')[1].split('            admin:')[0];
  const admin = workflow.split('            admin:')[1].split('      - name: Read image version')[0];
  for (const part of [push, api, admin]) {
    for (const file of ['miniprogram/config/env.js', 'miniprogram/project.config.json', 'scripts/switch-miniapp-env.cjs']) {
      assert.ok(part.includes('"' + file + '"'), file);
    }
  }
  assert.match(workflow, /node scripts\/switch-miniapp-env\.cjs --check/);
  assert.ok(workflow.includes('com.growthclub.environment=${RELEASE_ENV}'));
  assert.ok(workflow.includes('${image}:${RELEASE_ENV}-sha-${short_sha}'));
});
