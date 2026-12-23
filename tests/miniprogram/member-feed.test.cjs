const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');

function loadMemberBehavior(request, app) {
  let definition;
  const cached = [];
  const context = {
    module: { exports: {} },
    Behavior(value) { definition = value; },
    getApp() { return app || { globalData: { state: { feedBadge: { count: 99, total: 125 } } }, invalidateRefresh() { this.invalidated = true; } }; },
    require(name) {
      if (name.endsWith('/services/request')) return { request };
      if (name.endsWith('/utils/errorMap')) return { toast() {} };
      if (name.endsWith('/utils/identityStore')) return { readDrafts: () => ({}), writeDraft() {}, clearDraft() {}, cacheState(value) { cached.push(value); } };
      if (name.endsWith('/utils/ui-model')) return {};
      return {};
    }
  };
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../../miniprogram/behaviors/member-ui.js'), 'utf8'), context);
  return { definition, cached };
}

test('feed badge uses the full total instead of a hard-coded 99 cap', () => {
  const { definition } = loadMemberBehavior(() => Promise.resolve({}));
  const bar = { data: {}, setData(value) { Object.assign(this.data, value); } };
  const page = { getTabBar: () => bar, setData() {} };
  definition.methods.syncFeedBadge.call(page, { feedBadge: { count: 99, total: 125, hide: false } });
  assert.equal(bar.data.feedCount, 125);
});

test('feed read clears the badge immediately after a successful request', async () => {
  const app = { globalData: { state: { feedBadge: { count: 99, total: 125 } } }, invalidateRefresh() { this.invalidated = true; } };
  const bar = { data: {}, setData(value) { Object.assign(this.data, value); } };
  const page = { data: { readingFeed: false }, getTabBar: () => bar, setData(value) { Object.assign(this.data, value); } };
  const { definition, cached } = loadMemberBehavior(() => Promise.resolve({ ok: true, count: 0, total: 0 }), app);
  page.syncFeedBadge = definition.methods.syncFeedBadge;
  await definition.methods.readFeed.call(page);
  assert.equal(app.invalidated, true);
  assert.equal(bar.data.feedCount, 0);
  assert.equal(page.data['state.feedBadge'].total, 0);
  assert.equal(cached.length, 1);
});

test('notification read-all exposes loading state and marks local items read', async () => {
  let definition;
  let release;
  const events = [];
  const request = () => new Promise(resolve => { release = resolve; });
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../../miniprogram/components/notice-sheet/index.js'), 'utf8'), {
    Component(value) { definition = value; },
    require(name) {
      if (name.endsWith('/services/request')) return { request };
      if (name.endsWith('/utils/errorMap')) return { toast() {} };
      if (name.endsWith('/utils/date')) return { dateTime: value => String(value || '') };
      return {};
    }
  });
  const page = {
    data: { readingAll: false, notifications: [{ id: 1, read: false }], items: [{ id: 1, read: false }] },
    setData(value) { Object.assign(this.data, value); },
    triggerEvent(name) { events.push(name); }
  };
  const task = definition.methods.readAll.call(page);
  assert.equal(page.data.readingAll, true);
  release({ ok: true });
  await task;
  assert.equal(page.data.readingAll, false);
  assert.equal(page.data.notifications[0].read, true);
  assert.equal(page.data.items[0].read, true);
  assert.deepEqual(events, ['readall']);
});
