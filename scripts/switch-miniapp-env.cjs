#!/usr/bin/env node
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const configFile = 'miniprogram/config/env.js';
const projectFile = 'miniprogram/project.config.json';
const privateFile = 'miniprogram/project.private.config.json';
const backendFile = 'backend/src/main/resources/application.yml';
const viteFile = 'admin-web/vite.config.js';
const currentPattern = /^const CURRENT_ENV = ['"]([^'"]+)['"];[ \t]*$/m;

function parseArgs(argv) {
  let root = path.resolve(__dirname, '..'), environment, check = false;
  for (let i = 0; i < argv.length; i++) {
    const value = argv[i];
    if (value === '--root') {
      if (!argv[i + 1] || argv[i + 1].startsWith('--')) throw Error('--root requires a directory.');
      root = path.resolve(argv[++i]);
    } else if (value === '--check') check = true;
    else if (!environment && ['test', 'prod'].includes(value)) environment = value;
    else throw Error('Unexpected argument: ' + value);
  }
  if (!environment && !check) throw Error('Usage: switch-miniapp-env.bat <test|prod> [--check]');
  return { root, environment, check };
}

function replaceOnce(source, pattern, replacement, label) {
  const matches = [...source.matchAll(new RegExp(pattern.source, pattern.flags.replace('g', '') + 'g'))];
  if (matches.length !== 1) throw Error('Expected exactly one ' + label + '; found ' + matches.length + '.');
  return source.replace(pattern, replacement);
}

function loadConfig(source) {
  const sandbox = { module: { exports: {} } };
  vm.runInNewContext(source, sandbox, { timeout: 1000, filename: configFile });
  const config = sandbox.module.exports;
  if (!['test', 'prod'].includes(config.CURRENT_ENV)) throw Error('Invalid CURRENT_ENV.');
  for (const name of ['test', 'prod']) {
    const origin = config.ENV_CONFIG?.[name]?.origin;
    const url = new URL(origin);
    if (url.protocol !== 'https:' || url.origin !== origin) throw Error(name + ' requires an HTTPS origin.');
  }
  const origin = config.ENV_CONFIG[config.CURRENT_ENV].origin;
  if (config.currentBaseUrl() !== origin + '/api') throw Error('Mini program API does not match CURRENT_ENV.');
  return { environment: config.CURRENT_ENV, origin };
}

function updateProject(source, environment, filename) {
  const config = JSON.parse(source);
  if (!config.setting || typeof config.setting !== 'object' || Array.isArray(config.setting)) {
    throw Error('Missing setting object in ' + filename);
  }
  if (config.setting.urlCheck === (environment === 'prod')) return source;
  config.setting.urlCheck = environment === 'prod';
  const eol = source.includes('\r\n') ? '\r\n' : '\n';
  return JSON.stringify(config, null, 2).replace(/\n/g, eol) + (/\r?\n$/.test(source) ? eol : '');
}

function createPlan(root, requested) {
  const read = name => fs.readFileSync(path.join(root, name), 'utf8');
  const before = read(configFile);
  const current = before.match(currentPattern)?.[1];
  const environment = requested || current;
  if (!['test', 'prod'].includes(environment)) throw Error('Cannot determine environment.');
  const after = replaceOnce(before, currentPattern, "const CURRENT_ENV = '" + environment + "';", 'CURRENT_ENV');
  const config = loadConfig(after);
  const files = [{ filename: configFile, before, after }];
  function add(filename, update) {
    const original = read(filename);
    files.push({ filename, before: original, after: update(original) });
  }
  add(backendFile, source => {
    for (const [key, variable, value] of [
      ['public-base-url', 'FILE_PUBLIC_BASE_URL', config.origin + '/api'],
      ['base-url', 'APP_BASE_URL', config.origin]
    ]) {
      const pattern = new RegExp('^([ \\t]+' + key + ':[ \\t]*)\\$\\{' + variable + ':[^\\r\\n]*$', 'm');
      source = replaceOnce(source, pattern, (_match, prefix) => prefix + '${' + variable + ':' + value + '}', variable);
    }
    return source;
  });
  add(viteFile, source => replaceOnce(source, /(target:\s*process\.env\.API_PROXY_TARGET\s*\|\|\s*)['"][^'"]+['"]/,
    (_match, prefix) => prefix + "'" + config.origin + "'", 'Vite proxy target'));
  add(projectFile, source => updateProject(source, environment, projectFile));
  if (fs.existsSync(path.join(root, privateFile))) {
    add(privateFile, source => updateProject(source, environment, privateFile));
  }
  return { ...config, files };
}

function applyPlan(root, plan) {
  const attempted = [];
  try {
    for (const file of plan.files.filter(file => file.before !== file.after)) {
      attempted.push(file);
      fs.writeFileSync(path.join(root, file.filename), file.after);
    }
    if (createPlan(root, plan.environment).files.some(file => file.before !== file.after)) {
      throw Error('Post-switch verification failed.');
    }
  } catch (error) {
    const unrestored = [];
    for (const file of attempted.reverse()) {
      try { fs.writeFileSync(path.join(root, file.filename), file.before); }
      catch { unrestored.push(file.filename); }
    }
    if (unrestored.length) throw Error(error.message + ' Cannot restore: ' + unrestored.join(', '));
    throw error;
  }
  return attempted.length;
}

try {
  const { root, environment, check } = parseArgs(process.argv.slice(2));
  const plan = createPlan(root, environment);
  if (check) {
    const mismatch = plan.files.filter(file => file.before !== file.after);
    if (mismatch.length) throw Error('Environment mismatch (' + plan.environment + '): ' + mismatch.map(file => file.filename).join(', '));
    console.log('Environment verified: ' + plan.environment);
  } else {
    console.log('Environment switched to ' + plan.environment + '; updated ' + applyPlan(root, plan) + ' file(s).');
  }
  console.log('Mini program API: ' + plan.origin + '/api');
  console.log('Backend URL defaults / admin dev proxy: ' + plan.origin);
  console.log('Mini program URL check: ' + (plan.environment === 'prod'));
  console.log('Server .env, credentials, databases and gateway configuration are unchanged.');
  console.log('Review and commit the related changes, then push main/master to build images in GitHub Actions.');
} catch (error) {
  console.error(error.message);
  process.exitCode = 1;
}
