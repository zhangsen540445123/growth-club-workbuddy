import test from 'node:test';
import assert from 'node:assert/strict';
import { sourceLabel, taskProgress } from '../../admin-web/src/vod-task.mjs';

test('task source labels include existing meetings and local uploads', () => {
  assert.equal(sourceLabel({sourceType: 'TENCENT_MEETING'}), '腾讯会议录像');
  assert.equal(sourceLabel({sourceType: 'LOCAL_UPLOAD'}), '本地上传');
});
test('local receiving and handoff keep progress truthful without inventing transcoding progress', () => {
  const receiving = taskProgress({sourceType: 'LOCAL_UPLOAD', state: 'WAITING_UPLOAD', expectedBytes: 100, receivedBytes: 40, downloadedBytes: 0, uploadedBytes: 0});
  assert.equal(receiving.value, 40);
  assert.equal(receiving.text, '上传到服务器 40% · 上传 VOD 0%');
  const assembling = taskProgress({sourceType: 'LOCAL_UPLOAD', state: 'ASSEMBLING', expectedBytes: 100, receivedBytes: 100, downloadedBytes: 0});
  assert.equal(assembling.value, 100);
  const uploading = taskProgress({sourceType: 'LOCAL_UPLOAD', state: 'UPLOADING', expectedBytes: 100, receivedBytes: 100, downloadedBytes: 100, uploadedBytes: 25});
  assert.equal(uploading.value, 125);
  assert.equal(uploading.text, '上传到服务器 100% · 上传 VOD 25%');
});
test('meeting tasks preserve the separate download and VOD upload stages', () => {
  assert.equal(taskProgress({sourceType: 'TENCENT_MEETING', expectedBytes: 100, downloadedBytes: 20, uploadedBytes: 0}).text, '下载到服务器 20% · 上传 VOD 0%');
});
