const test = require('node:test');
const assert = require('node:assert/strict');
const formatter = import('../../admin-web/src/recording-size.mjs');

test('recording size uses decimal MB, GB and TB with two decimal places', async () => {
  const { recordingSizeText } = await formatter;
  for (const [bytes, expected] of [
    [70801828, '70.80 MB'],
    [1e6, '1.00 MB'],
    [999e6, '999.00 MB'],
    [1e9, '1.00 GB'],
    [2.345e9, '2.35 GB'],
    [1e12, '1.00 TB'],
    [2.345e12, '2.35 TB'],
    ['70801828', '70.80 MB'],
  ]) assert.equal(recordingSizeText(bytes), expected);
});

test('small valid recordings never appear as zero MB', async () => {
  const { recordingSizeText } = await formatter;
  assert.equal(recordingSizeText(1), '<0.01 MB');
  assert.equal(recordingSizeText(9999), '<0.01 MB');
  assert.equal(recordingSizeText(10000), '0.01 MB');
});

test('missing or invalid sizes do not pretend to be a zero-byte recording', async () => {
  const { recordingSizeText } = await formatter;
  for (const value of [undefined, null, '', 0, -1, NaN, Infinity, 'invalid']) {
    assert.equal(recordingSizeText(value), '大小暂不可用');
  }
});
