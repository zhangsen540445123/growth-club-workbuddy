const test = require('node:test');
const assert = require('node:assert/strict');
const { selectPlayback } = require('../../miniprogram/services/media-playback');
test('VOD selects MP4 fallback without dropping authorization or download flags', () => {
  const descriptor = { url: 'https://vod.example/a.m3u8', contentType: 'application/vnd.apple.mpegurl', canDownload: false, expiresAt: '2030-01-01T00:00:00Z', variants: [{ format: 'mp4', url: 'https://vod.example/a.mp4?Signature=abc' }] };
  assert.equal(selectPlayback(descriptor).format, 'm3u8');
  const fallback = selectPlayback(descriptor, 'mp4');
  assert.equal(fallback.format, 'mp4'); assert.equal(fallback.canDownload, false); assert.equal(fallback.expiresAt, descriptor.expiresAt);
  assert.equal(fallback.url, descriptor.variants[0].url);
});
test('legacy relative local playback remains supported and invalid schemes are rejected', () => {
  assert.match(selectPlayback({ url: '/api/media/stream/token' }).url, /^https:\/\/.+\/api\/media\/stream\/token$/);
  for (const url of ['', 'file:///video', 'javascript:alert(1)']) assert.throws(() => selectPlayback({ url }));
});
