const { request, upload } = require('./request');
const { mediaUrl } = require('../utils/page');
const identityStore = require('../utils/identityStore');

function saveAvatar(selection, onSaved) {
  const app = getApp();
  const userId = ((app.globalData.state || {}).profile || {}).userId;
  let saved = null;
  return (selection.localPath
    ? upload('/files/upload', selection.localPath, { visibility: 'public' })
    : Promise.resolve(selection)).then(function (file) {
    return request('/member/profile/avatar', { method: 'POST', data: { path: file.path } });
  }).then(function (result) {
    saved = { avatar: result.avatar, avatarUrl: mediaUrl(result.avatar, result.avatarUrl) };
    const state = app.globalData.state;
    if (state && state.profile && state.profile.userId === userId) {
      state.profile = Object.assign({}, state.profile, saved);
      identityStore.cacheState(state);
    }
    if (onSaved) onSaved(saved.avatarUrl);
    return app.refreshState();
  }).then(function (state) {
    if (!state) throw new Error('头像已保存，资料刷新失败，请稍后重试。');
    return saved;
  }).catch(function (error) {
    if (saved) {
      const refreshError = new Error('头像已保存，资料刷新失败，请稍后重试。');
      refreshError.avatarSaved = true;
      refreshError.avatarUrl = saved.avatarUrl;
      throw refreshError;
    }
    throw error;
  });
}

module.exports = { saveAvatar };
