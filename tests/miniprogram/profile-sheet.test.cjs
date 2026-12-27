const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

function profileSheet(options = {}) {
  const state = {
    profile: {userId: 'profile-fixture', role: options.role || 'member', displayName: 'Before', avatar: 'old-path', avatarUrl: 'https://files.example/old.png', customTag: 'Old tag'},
    identity: {customTag: 'Old tag'}, feedBadge: {hide: false}
  };
  const requests = [], messages = [], events = [], cached = [];
  let definition;
  const app = {
    globalData: {state}, invalidateRefresh() {},
    refreshState: async () => options.refresh ? options.refresh(app) : app.globalData.state
  };
  const uploader = {data: {busy: false}, uploadPending: () => options.upload ? options.upload() : Promise.resolve({path: 'uploaded-path', url: 'https://files.example/new.png'})};
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../../miniprogram/components/profile-sheet/index.js'), 'utf8'), {
    Component: value => { definition = value; }, getApp: () => app,
    require: name => {
      if (name.endsWith('/request')) return {request: async (url, input) => {
        requests.push({url, ...input});
        if (options.request) return options.request(url, input);
        return {display_name: input.data.displayName, ...(input.data.avatarPath ? {avatar: input.data.avatarPath, avatarUrl: 'https://files.example/new.png'} : {}), ...(input.data.tag !== undefined ? {customTag: input.data.tag, displayTag: input.data.tag} : {}), feedBadge: {hide: input.data.hideFeedBadge}};
      }};
      if (name.endsWith('/errorMap')) return {toast: value => messages.push(value.message || value)};
      if (name.endsWith('/page')) return {mediaUrl: (value, url) => url || value};
      if (name.endsWith('/membership')) return require('../../miniprogram/utils/membership');
      if (name.endsWith('/identityStore')) return {cacheState: value => cached.push(structuredClone(value))};
      return {};
    }
  });
  const sheet = {
    data: {...structuredClone(definition.data), state},
    setData(value) { Object.assign(this.data, value); },
    triggerEvent(...args) { events.push(args); },
    selectComponent() { return uploader; },
    ...definition.methods
  };
  const observe = (show = true, current = app.globalData.state) => definition.observers['show,state'].call(sheet, show, current);
  observe();
  return {sheet, app, uploader, requests, messages, events, cached, observe};
}

test('avatar, name, staff tag and reminder are saved by one profile request', async () => {
  const {sheet, requests, messages, cached} = profileSheet({role: 'admin'});
  sheet.chooseAvatar({detail: {avatarUrl: 'wxfile://chosen.png'}});
  sheet.nameInput({detail: {value: 'After'}});
  sheet.tagInput({detail: {value: 'New tag'}});
  sheet.badgeChange({detail: {value: false}});
  assert.equal(sheet.data.avatar, 'wxfile://chosen.png');
  assert.equal(requests.length, 0);
  await sheet.saveProfile();
  assert.equal(requests.length, 1);
  assert.equal(requests[0].url, '/member/profile');
  assert.deepEqual({...requests[0].data}, {displayName: 'After', avatarPath: 'uploaded-path', tag: 'New tag', hideFeedBadge: true});
  assert.equal(sheet.data.avatar, 'https://files.example/new.png');
  assert.equal(sheet.data.avatarLocalPath, '');
  assert.equal(sheet.data.saving, false);
  assert.equal(cached[0].identity.customTag, 'New tag');
  assert.equal(messages.at(-1), '资料已保存');
});

test('name-only save preserves avatar and omits tag for a member', async () => {
  const {sheet, requests, uploader} = profileSheet();
  uploader.uploadPending = () => { throw new Error('must not upload'); };
  sheet.nameInput({detail: {value: ' Name only '}});
  sheet.tagInput({detail: {value: 'Not allowed'}});
  await sheet.saveProfile();
  assert.deepEqual({...requests[0].data}, {displayName: 'Name only', hideFeedBadge: false});
  assert.equal(sheet.data.avatar, 'https://files.example/old.png');
});

test('existing staff roles keep tag editing while members cannot edit tags', () => {
  for (const role of ['admin', 'operator', 'assistant', 'member']) {
    const {sheet} = profileSheet({role});
    assert.equal(sheet.data.canSetTag, role !== 'member');
  }
});

test('background state refresh does not overwrite unfinished profile edits', () => {
  const {sheet, app, observe} = profileSheet({role: 'operator'});
  sheet.nameInput({detail: {value: 'Unsaved name'}});
  sheet.tagInput({detail: {value: 'Unsaved tag'}});
  sheet.badgeChange({detail: {value: false}});
  sheet.avatarChanged({detail: {localPath: 'wxfile://album.png', url: 'wxfile://album.png', fileName: 'Album'}});
  observe(true, structuredClone(app.globalData.state));
  assert.equal(sheet.data.name, 'Unsaved name');
  assert.equal(sheet.data.customTag, 'Unsaved tag');
  assert.equal(sheet.data.badgeEnabled, false);
  assert.equal(sheet.data.avatar, 'wxfile://album.png');
});

test('duplicate saves and edits during submission are ignored', async () => {
  let release;
  const {sheet, requests} = profileSheet({request: () => new Promise(resolve => { release = resolve; })});
  const first = sheet.saveProfile();
  await new Promise(resolve => setImmediate(resolve));
  await sheet.saveProfile();
  sheet.nameInput({detail: {value: 'Too late'}});
  sheet.chooseAvatar({detail: {avatarUrl: 'wxfile://too-late.png'}});
  assert.equal(sheet.data.name, 'Before');
  assert.equal(requests.length, 1);
  release({display_name: 'Before'});
  await first;
});

test('invalid name and image still being prepared do not submit', async () => {
  const {sheet, requests, uploader} = profileSheet();
  sheet.nameInput({detail: {value: ' '}});
  await sheet.saveProfile();
  assert.equal(requests.length, 0);
  sheet.nameInput({detail: {value: 'Valid'}});
  uploader.data.busy = true;
  await sheet.saveProfile();
  assert.equal(requests.length, 0);
  assert.equal(sheet.data.saving, false);
});

test('upload failure keeps selected preview and never submits profile', async () => {
  const {sheet, requests, messages} = profileSheet({upload: () => Promise.reject(new Error('Upload failed'))});
  sheet.chooseAvatar({detail: {avatarUrl: 'wxfile://retry.png'}});
  await sheet.saveProfile();
  assert.equal(requests.length, 0);
  assert.equal(sheet.data.avatarLocalPath, 'wxfile://retry.png');
  assert.equal(sheet.data.saving, false);
  assert.deepEqual(messages, ['Upload failed']);
});

test('profile rejection retains uploaded path for retry without claiming success', async () => {
  const {sheet, messages, events} = profileSheet({request: () => Promise.reject(new Error('Save failed'))});
  sheet.chooseAvatar({detail: {avatarUrl: 'wxfile://retry.png'}});
  await sheet.saveProfile();
  assert.equal(sheet.data.avatarLocalPath, '');
  assert.equal(sheet.data.avatarPath, 'uploaded-path');
  assert.equal(sheet.data.saving, false);
  assert.deepEqual(messages, ['Save failed']);
  assert.equal(events.length, 0);
});

test('refresh failure keeps saved state and reports that refresh failed', async () => {
  const {sheet, app, messages, events, observe} = profileSheet({role: 'assistant', refresh: () => Promise.reject(new Error('Offline'))});
  sheet.nameInput({detail: {value: 'Saved name'}});
  sheet.tagInput({detail: {value: 'Saved tag'}});
  sheet.chooseAvatar({detail: {avatarUrl: 'wxfile://saved.png'}});
  await sheet.saveProfile();
  assert.deepEqual(messages, ['资料已保存，刷新失败，请重新打开资料确认']);
  assert.equal(events.length, 0);
  assert.equal(app.globalData.state.profile.displayName, 'Saved name');
  assert.equal(app.globalData.state.identity.customTag, 'Saved tag');
  observe(false); observe();
  assert.equal(sheet.data.name, 'Saved name');
  assert.equal(sheet.data.avatar, 'https://files.example/new.png');
  assert.equal(sheet.data.customTag, 'Saved tag');
});

test('switching accounts during upload cannot submit edits under the new identity', async () => {
  let release;
  const {sheet, app, requests, cached} = profileSheet({upload: () => new Promise(resolve => { release = resolve; })});
  sheet.chooseAvatar({detail: {avatarUrl: 'wxfile://old-user.png'}});
  const saving = sheet.saveProfile();
  await new Promise(resolve => setImmediate(resolve));
  app.globalData.state = {profile: {userId: 'another-user', displayName: 'Other'}};
  release({path: 'uploaded-path'});
  await saving;
  assert.equal(requests.length, 0);
  assert.equal(cached.length, 0);
  assert.equal(app.globalData.state.profile.displayName, 'Other');
});

test('closing and reopening discards unsaved selections without server writes', () => {
  const {sheet, observe, requests} = profileSheet();
  sheet.nameInput({detail: {value: 'Unsaved'}});
  sheet.chooseAvatar({detail: {avatarUrl: 'wxfile://unsaved.png'}});
  observe(false); observe();
  assert.equal(sheet.data.name, 'Before');
  assert.equal(sheet.data.avatarLocalPath, '');
  assert.equal(sheet.data.avatar, 'https://files.example/old.png');
  assert.equal(requests.length, 0);
});
