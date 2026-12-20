const test = require('node:test');
const assert = require('node:assert/strict');
const {createReviewDraftSync} = require('../../miniprogram/utils/review-draft-sync');

test('latest draft is snapshotted and requests are serialized before submission', async () => {
  const calls = [], statuses = [];
  let release;
  const sync = createReviewDraftSync(payload => {
    calls.push(payload);
    return calls.length === 1 ? new Promise(resolve => { release = resolve; }) : Promise.resolve();
  }, () => 'member-a', (...s) => statuses.push(s));
  const answers = ['first'];
  sync.schedule({week:'2026-12-14',answers});
  sync.flush();
  await Promise.resolve();
  answers[0] = 'second';
  sync.schedule({week:'2026-12-14',answers});
  const finished = sync.flush();
  answers[0] = 'unsaved mutation';
  assert.equal(calls.length, 1);
  release();
  await finished;
  assert.deepEqual(calls.map(x=>x.answers[0]), ['first','second']);
  assert.deepEqual(statuses.at(-1), ['saved','2026-12-14']);
  await sync.dispose();
});

test('failed draft stays retryable and never crosses login identities', async () => {
  let user = 'a', writes = 0;
  const statuses = [];
  const sync = createReviewDraftSync(() => { writes++; return Promise.reject(new Error('offline')); }, () => user, (...s) => statuses.push(s));
  sync.schedule({week:'2026-12-14',answers:['draft']});
  await sync.flush();
  assert.equal(statuses.at(-1)[0], 'failed');
  sync.schedule({week:'2026-12-14',answers:['other draft']});
  user = 'b';
  await sync.flush();
  assert.equal(writes, 1);
  await sync.dispose();
});
