const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');

function compose({drafts = {}, posts = [], post = {}} = {}) {
  let definition;
  const calls = [], events = [];
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../../miniprogram/components/member-overlays/index.js'), 'utf8'), {
    Component: value => { definition = value; },
    require: name => {
      if (name.endsWith('/request')) return {request: async (url, options) => { calls.push({url, ...options}); return {ok: true}; }};
      if (name.endsWith('/errorMap')) return {toast() {}};
      if (name.endsWith('/identityStore')) return {
        readDrafts: () => drafts,
        writeDraft: (key, value) => { drafts[key] = value; },
        clearDraft: key => { delete drafts[key]; }
      };
      if (name.endsWith('/ui-model')) return require('../../miniprogram/utils/ui-model');
      if (name.endsWith('/celebration')) return require('../../miniprogram/utils/celebration');
      return {};
    }
  });
  const courses = [{id: 7, title: 'Course', published: true}, {id: 8, title: 'Other course', published: true}];
  const sheet = {
    data: {...structuredClone(definition.data), state: {config: {courses}, posts}, post, courseId: 7, courses},
    setData(value) { Object.assign(this.data, value); },
    triggerEvent(...args) { events.push(args); },
    ...definition.methods
  };
  return {sheet, drafts, calls, events};
}

test('new course assignment saves a public draft and submits publicly', async () => {
  const {sheet, drafts, calls, events} = compose();
  sheet.showPanel('assignment');
  assert.equal(sheet.data.assignmentCompose, true);
  assert.equal(sheet.data.visIndex, 0);
  sheet.inputBody({detail: {value: 'My course work'}});
  assert.equal(drafts['assignment:7'].visibility, 'public');
  await sheet.submitCompose();
  assert.equal(calls[0].url, '/member/posts');
  assert.equal(calls[0].data.kind, 'assignment');
  assert.equal(calls[0].data.courseId, 7);
  assert.equal(calls[0].data.visibility, 'public');
  assert.equal(events.at(-1)[0], 'done');
  assert.equal(drafts['assignment:7'], undefined);
});

test('private assignment drafts keep their text but cannot restore private visibility', async () => {
  const {sheet, drafts, calls} = compose({drafts: {'assignment:7': {body: 'Unfinished work', visibility: 'private'}}});
  sheet.showPanel('assignment');
  assert.equal(sheet.data.body, 'Unfinished work');
  assert.equal(sheet.data.visIndex, 0);
  sheet.visChange({detail: {value: '1'}});
  assert.equal(sheet.data.visIndex, 0);
  assert.equal(drafts['assignment:7'].visibility, 'public');
  sheet.data.visIndex = 1;
  sheet.persistCompose();
  assert.equal(drafts['assignment:7'].visibility, 'public');
  await sheet.submitCompose();
  assert.equal(calls[0].data.visibility, 'public');
});

test('resubmitting existing private work and changing course both use public visibility', async () => {
  const {sheet, calls} = compose({posts: [{id: 20, name: '我', task: 7, kind: 'assignment', private: true, body: 'Saved work'}]});
  sheet.showPanel('assignment');
  assert.equal(sheet.data.body, 'Saved work');
  assert.equal(sheet.data.visIndex, 0);
  await sheet.submitCompose();
  assert.equal(calls[0].data.id, 20);
  assert.equal(calls[0].data.visibility, 'public');
  sheet.showPanel('assignment');
  sheet.courseChange({detail: {value: '1'}});
  assert.equal(sheet.data.selectedCourse, 8);
  assert.equal(sheet.data.assignmentCompose, true);
  assert.equal(sheet.data.visIndex, 0);
});

test('generic edit entry also publishes assignment edits', async () => {
  const post = {id: 20, task: 7, kind: 'assignment', private: true, body: 'Saved work', title: 'Course'};
  const {sheet, calls} = compose({post, drafts: {'edit:20': {body: 'Edited work', visibility: 'private'}}});
  sheet.showPanel('edit');
  assert.equal(sheet.data.assignmentCompose, true);
  assert.equal(sheet.data.body, 'Edited work');
  assert.equal(sheet.data.visIndex, 0);
  await sheet.submitCompose();
  assert.equal(calls[0].data.id, 20);
  assert.equal(calls[0].data.kind, 'assignment');
  assert.equal(calls[0].data.visibility, 'public');
});

test('ordinary posts and good news retain private visibility after using assignment entry', async () => {
  for (const kind of ['post', 'goodnews', 'edit']) {
    const {sheet, calls, drafts} = compose({post: {id: 21, kind: 'post', private: true, body: 'Private post'}});
    sheet.showPanel('assignment');
    sheet.showPanel(kind);
    assert.equal(sheet.data.assignmentCompose, false);
    sheet.inputBody({detail: {value: 'Private post'}});
    sheet.visChange({detail: {value: '1'}});
    assert.equal(sheet.data.visIndex, 1);
    assert.equal(drafts[sheet.draftKey].visibility, 'private');
    await sheet.submitCompose();
    assert.equal(calls[0].data.visibility, 'private');
  }
});
