const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');

function reviewSheet(state, local = {}) {
  let definition;
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../../miniprogram/components/feedback-sheet/index.js'), 'utf8'), {
    Component: value => { definition = value; },
    require: name => {
      if (name.endsWith('/date')) return {monday: () => '2026-12-21'};
      if (name.endsWith('/identityStore')) return {readDrafts: () => local};
      return {};
    }
  });
  return {
    data: {state, questions: ['First', 'Second']},
    setData(value) { Object.assign(this.data, JSON.parse(JSON.stringify(value))); },
    loadActivity(week) { this.activityWeek = week; },
    initReview: definition.methods.initReview
  };
}

test('current and historical weeks restore submitted answers and visibility', () => {
  for (const week of ['2026-12-21', '2026-12-14']) {
    const saved = {answers: ['Saved answer', ''], visibility: 'public', postId: 7};
    const sheet = reviewSheet({reviews: {[week]: saved}});
    sheet.initReview(week);
    assert.deepEqual(sheet.data.answers, ['Saved answer', '']);
    assert.equal(sheet.data.visibility, 'public');
    assert.equal(sheet.activityWeek, week);
    sheet.data.answers[0] = 'Unsaved change';
    assert.equal(saved.answers[0], 'Saved answer');
  }
});

test('local draft overrides cloud draft, which overrides submitted review', () => {
  const key = 'review:2026-12-21';
  const state = {
    reviews: {'2026-12-21': {answers: ['Submitted'], visibility: 'public'}},
    drafts: {[key]: {answers: ['Cloud draft'], visibility: 'private'}}
  };
  const cloud = reviewSheet(state);
  cloud.initReview('2026-12-21');
  assert.deepEqual(cloud.data.answers, ['Cloud draft', '']);
  assert.equal(cloud.data.visibility, 'private');
  const local = reviewSheet(state, {[key]: {answers: ['', 'Local draft'], visibility: 'public'}});
  local.initReview('2026-12-21');
  assert.deepEqual(local.data.answers, ['', 'Local draft']);
  assert.equal(local.data.visibility, 'public');
});

test('a new week starts empty and an intentionally empty draft stays empty', () => {
  const fresh = reviewSheet({});
  fresh.initReview('2026-12-21');
  assert.deepEqual(fresh.data.answers, ['', '']);
  assert.equal(fresh.data.visibility, 'private');
  for (const state of [{}, {reviews: {'2026-12-21': {answers: ['Submitted']}}}]) {
    const sheet = reviewSheet(state, {'review:2026-12-21': {answers: [], visibility: 'private'}});
    sheet.initReview('2026-12-21');
    assert.deepEqual(sheet.data.answers, ['', '']);
    assert.equal(sheet.data.visibility, 'private');
  }
});
