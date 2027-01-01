const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const MiB = 1024 * 1024;
const originalPath = 'wxfile://desktop-original.png';
const savedPath = 'wxfile://saved-desktop.png';
const fileName = 'desktop-image.png';
const plain = value => JSON.parse(JSON.stringify(value));

function uploader(options = {}) {
  let definition;
  const choices = [], compressions = [], saves = [], uploads = [], events = [], messages = [];
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../../miniprogram/components/image-uploader/index.js'), 'utf8'), {
    Component: value => { definition = value; },
    wx: {
      chooseMedia: input => choices.push(input),
      compressImage: input => compressions.push(input),
      getFileSystemManager: () => ({saveFile: input => saves.push(input)})
    },
    require: name => {
      if (name.endsWith('/request')) return {upload: (url, filePath, input) => {
        uploads.push({url, filePath, ...plain(input)});
        return options.upload ? options.upload() : Promise.resolve({path: 'uploaded-image'});
      }};
      if (name.endsWith('/errorMap')) return {toast: value => messages.push(value.message || value)};
      if (name.endsWith('/page')) return {mediaUrl: value => value};
      if (name.endsWith('/member-image')) return {protectedUrl: () => false};
      if (name.endsWith('/image-size') || name.endsWith('/appearance')) return {};
      throw Error('Unexpected dependency: ' + name);
    }
  });
  const defaults = Object.fromEntries(Object.entries(definition.properties).map(([key, property]) => [key, property.value]));
  const component = {
    data: {...defaults, ...plain(definition.data), deferred: true, visibility: 'private', ...options.data},
    setData(patch) { Object.assign(this.data, patch); },
    triggerEvent(name, detail) { events.push({name, detail: plain(detail)}); },
    ...definition.methods
  };
  function select(size) {
    component.choose();
    assert.equal(choices.length, 1);
    choices[0].success({tempFiles: [{tempFilePath: originalPath, size, name: fileName}]});
  }
  return {component, select, compressions, saves, uploads, events, messages};
}

function selected(component) {
  const {path, localPath, fileName, preview} = component.data;
  return {path, localPath, fileName, preview};
}

for (const size of [1200001, 1.5 * MiB, 2 * MiB]) {
  test('deferred desktop compression failure persists the original at ' + size + ' bytes', () => {
    const h = uploader();
    h.select(size);
    assert.equal(h.component.data.busy, true);
    assert.equal(h.compressions.length, 1);
    assert.equal(h.compressions[0].src, originalPath);
    h.compressions[0].fail({errMsg: 'compressImage:fail not supported'});
    assert.equal(h.saves.length, 1);
    assert.equal(h.saves[0].tempFilePath, originalPath);
    assert.equal(h.component.data.busy, true);
    assert.equal(h.events.length, 0);
    assert.equal(h.uploads.length, 0);

    h.saves[0].success({savedFilePath: savedPath});
    assert.equal(h.component.data.busy, false);
    assert.deepEqual(selected(h.component), {path: '', localPath: savedPath, fileName, preview: savedPath});
    assert.deepEqual(h.events, [{name: 'change', detail: {path: '', url: savedPath, localPath: savedPath, fileName, pending: true}}]);
    assert.equal(h.messages.length, 1);
    assert.equal(h.uploads.length, 0);
  });
}

test('deferred desktop compression failure rejects an original above 2 MiB without replacing the selection', () => {
  const previous = {path: 'existing-image', localPath: 'wxfile://previous.png', fileName: 'previous.png', preview: 'wxfile://previous.png'};
  const h = uploader({data: previous});
  h.select(2 * MiB + 1);
  assert.equal(h.compressions.length, 1);
  assert.equal(h.component.data.busy, true);
  h.compressions[0].fail({errMsg: 'compressImage:fail not supported'});

  assert.equal(h.component.data.busy, false);
  assert.deepEqual(selected(h.component), previous);
  assert.equal(h.saves.length, 0);
  assert.equal(h.uploads.length, 0);
  assert.equal(h.events.length, 0);
  assert.equal(h.messages.length, 1);
  assert.match(h.messages[0], /2 MB/);
});

test('local save failure clears busy without advertising readiness or replacing the selected image', () => {
  const previous = {path: 'existing-image', localPath: 'wxfile://previous.png', fileName: 'previous.png', preview: 'wxfile://previous.png'};
  const h = uploader({data: previous});
  h.select(2 * MiB);
  h.compressions[0].fail({errMsg: 'compressImage:fail not supported'});
  assert.equal(h.saves.length, 1);
  assert.equal(h.saves[0].tempFilePath, originalPath);
  assert.equal(h.component.data.busy, true);
  h.saves[0].fail({errMsg: 'saveFile:fail disk full'});

  assert.equal(h.component.data.busy, false);
  assert.deepEqual(selected(h.component), previous);
  assert.equal(h.events.length, 0);
  assert.equal(h.uploads.length, 0);
  assert.equal(h.messages.length, 1);
});

test('successful compression persists and selects the compressed file instead of the oversized original', () => {
  const h = uploader(), compressedPath = 'wxfile://desktop-compressed.png';
  h.select(3 * MiB);
  assert.equal(h.compressions.length, 1);
  assert.equal(h.compressions[0].src, originalPath);
  assert.equal(h.compressions[0].quality, 70);
  h.compressions[0].success({tempFilePath: compressedPath});
  assert.equal(h.saves.length, 1);
  assert.equal(h.saves[0].tempFilePath, compressedPath);
  assert.equal(h.component.data.busy, true);
  assert.equal(h.events.length, 0);
  assert.equal(h.uploads.length, 0);

  h.saves[0].success({savedFilePath: savedPath});
  assert.equal(h.component.data.busy, false);
  assert.deepEqual(selected(h.component), {path: '', localPath: savedPath, fileName, preview: savedPath});
  assert.deepEqual(h.events, [{name: 'change', detail: {path: '', url: savedPath, localPath: savedPath, fileName, pending: true}}]);
  assert.equal(h.uploads.length, 0);
});

test('uploadPending failure and retry reuse the persisted private image without losing the selection', async () => {
  const failure = Error('Upload failed'), result = {path: 'uploaded-private-image', url: 'https://files.example/private-image'};
  let attempts = 0;
  const h = uploader({upload: () => ++attempts === 1 ? Promise.reject(failure) : Promise.resolve(result)});
  h.select(2 * MiB);
  h.compressions[0].fail({errMsg: 'compressImage:fail not supported'});
  h.saves[0].success({savedFilePath: savedPath});
  const before = selected(h.component), progress = [];

  const first = h.component.uploadPending(message => progress.push(message));
  assert.equal(h.component.data.busy, true);
  assert.equal(progress.length, 2);
  await assert.rejects(first, error => error === failure);
  assert.equal(h.component.data.busy, false);
  assert.deepEqual(selected(h.component), before);
  assert.equal(progress.length, 2);
  assert.equal(h.events.length, 1);

  const retry = h.component.uploadPending(message => progress.push(message));
  assert.equal(h.component.data.busy, true);
  assert.deepEqual(await retry, result);
  assert.equal(h.component.data.busy, false);
  assert.deepEqual(selected(h.component), before);
  assert.equal(progress.length, 5);
  assert.deepEqual(h.uploads, Array.from({length: 2}, () => ({url: '/files/upload', filePath: savedPath, visibility: 'private'})));
  assert.equal(h.compressions.length, 1);
  assert.equal(h.saves.length, 1);
  assert.equal(h.events.length, 1);
});
