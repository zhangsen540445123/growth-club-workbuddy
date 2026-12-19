const { ensureLogin, getPending, storePending, clearPending } = require('./services/auth');
const { setToken } = require('./services/request');
const identityStore = require('./utils/identityStore');

App({
  globalData: {
    pendingToken: '',
    openid: '',
    pendingProfile: null,
    state: null,
    enums: null,
    ready: false,
    loginTask: null
  },
  onLaunch: function () {
    this.globalData.ready = false;
    const pending = getPending();
    this.globalData.pendingToken = pending.pendingToken || '';
    this.globalData.openid = pending.openid || '';
    this.globalData.pendingProfile = pending.profile || null;
  },
  login: function (force) {
    const app = this;
    if (force && app.globalData.loginTask) {
      return app.globalData.loginTask;
    }
    const task = ensureLogin(!!force).then(function (res) {
      if (res && res.requiresLogin) {
        app.globalData.state = null;
        app.globalData.ready = false;
        return res;
      }
      if (res && res.requiresPhone) {
        storePending(res.login, res.profile || app.globalData.pendingProfile);
        app.globalData.pendingToken = (res.login && res.login.pendingToken) || '';
        app.globalData.openid = (res.login && res.login.openid) || '';
        if (res.profile) app.globalData.pendingProfile = res.profile;
        app.globalData.state = null;
        app.globalData.ready = false;
        return { requiresPhone: true, login: res.login, profile: res.profile || app.globalData.pendingProfile };
      }
      if (res && res.token) {
        clearPending();
      }
      if (res && res.state) {
        app.globalData.state = res.state;
        identityStore.cacheState(res.state);
        app.globalData.ready = true;
      }
      return res;
    });
    if (force) {
      app.globalData.loginTask = task;
      const clearTask = function () { app.globalData.loginTask = null; };
      task.then(clearTask, clearTask);
    }
    return task;
  },
  refreshState: function () {
    const app = this;
    return ensureLogin(false).then(function (res) {
      if (res && res.requiresLogin) {
        app.globalData.state = null;
        app.globalData.ready = false;
        return null;
      }
      if (res && res.requiresPhone) {
        app.globalData.pendingToken = (res.login && res.login.pendingToken) || '';
        app.globalData.openid = (res.login && res.login.openid) || '';
        if (res.profile) app.globalData.pendingProfile = res.profile;
        return null;
      }
      if (res && res.state) {
        app.globalData.state = res.state;
        identityStore.cacheState(res.state);
        app.globalData.ready = true;
        return res.state;
      }
      return app.globalData.state;
    });
  },
  logout: function () {
    setToken('');
    clearPending();
    identityStore.clearAll();
    this.globalData.pendingToken = '';
    this.globalData.openid = '';
    this.globalData.pendingProfile = null;
    this.globalData.state = null;
    this.globalData.ready = false;
  }
});
