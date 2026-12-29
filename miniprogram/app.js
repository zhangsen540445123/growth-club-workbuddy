const { ensureLogin, getPending, storePending, clearPending } = require('./services/auth');
const { getToken, setToken, invalidateSession } = require('./services/request');
const identityStore = require('./utils/identityStore');
const { createPoller } = require('./utils/poller');
const appearance = require('./services/appearance');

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
  refreshSequence: 0,
  onLaunch: function (options) {
    appearance.init();
    this.capturePostTarget(options);
    this.restoreState();
    const pending = getPending();
    this.globalData.pendingToken = pending.pendingToken || '';
    this.globalData.openid = pending.openid || '';
    this.globalData.pendingProfile = pending.profile || null;
  },
  capturePostTarget: function (options) {
    const post=options&&options.query&&options.query.post;
    if (/^\d+$/.test(String(post||''))) this.globalData.postTarget=String(post);
  },
  onShow: function (options) {
    appearance.start();
    this.capturePostTarget(options);
    const app = this;
    if (!this.statePoller) this.statePoller = createPoller(function () {
      const page = getCurrentPages().slice(-1)[0];
      const token = getToken();
      return app.refreshState().then(function (state) {
        if ((token === getToken() || (!getToken() && !state)) && page === getCurrentPages().slice(-1)[0] && !page.data.uiPanel && !page.data.videoShow) {
          page.acceptLogin(state ? { state: state } : { requiresLogin: true });
        }
      });
    }, function () {
      const page = getCurrentPages().slice(-1)[0];
      return !!(getToken() && page && page.acceptLogin && page.data.bound && !page.data.uiPanel
        && !page.data.videoShow && !page.data.loadingMore && !page.data.loginBusy);
    });
    this.statePoller.start();
  },
  onHide: function () { appearance.stop(); if (this.statePoller) this.statePoller.stop(); },
  restoreState: function () {
    if (!getToken()) {
      this.globalData.state = null;
      this.globalData.ready = false;
      identityStore.clearCachedState();
      return null;
    }
    const state = this.globalData.state || identityStore.cachedState();
    if (!state || !state.profile) return null;
    this.globalData.state = state;
    this.globalData.ready = true;
    return state;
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
        identityStore.clearCachedState();
        return res;
      }
      if (res && res.requiresPhone) {
        storePending(res.login, res.profile || app.globalData.pendingProfile);
        app.globalData.pendingToken = (res.login && res.login.pendingToken) || '';
        app.globalData.openid = (res.login && res.login.openid) || '';
        if (res.profile) app.globalData.pendingProfile = res.profile;
        app.globalData.state = null;
        app.globalData.ready = false;
        identityStore.clearCachedState();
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
      const clearTask = function () { if(app.globalData.loginTask===task)app.globalData.loginTask = null; };
      task.then(clearTask, clearTask);
    }
    return task;
  },
  invalidateRefresh: function () {
    this.refreshSequence = (this.refreshSequence || 0) + 1;
    this.refreshTask = null;
  },
  refreshState: function () {
    const app = this;
    if (app.refreshTask) return app.refreshTask;
    const token = getToken();
    const sequence = (app.refreshSequence || 0) + 1;
    app.refreshSequence = sequence;
    const task = ensureLogin(false).then(function (res) {
      if (sequence !== app.refreshSequence) return app.globalData.state;
      if (getToken() !== token && !(res && res.requiresLogin && !getToken())) return null;
      if (res && res.requiresLogin) {
        app.globalData.state = null;
        app.globalData.ready = false;
        identityStore.clearCachedState();
        return null;
      }
      if (res && res.requiresPhone) {
        app.globalData.state = null;
        app.globalData.ready = false;
        identityStore.clearCachedState();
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
    app.refreshTask = task;
    const clear = function () { if (app.refreshTask === task) app.refreshTask = null; };
    task.then(clear, clear);
    return task;
  },
  clearMemberState: function () {
    if (this.statePoller) this.statePoller.stop();
    this.invalidateRefresh();
    identityStore.clearAll();
    identityStore.clearCachedState();
    this.globalData.state = null;
    this.globalData.ready = false;
    require('./services/member-image').clear();
    require('./services/archive-image').invalidateArchiveImage();
    ['postTarget','questionTarget','profileTarget','squareSearch','squareSearchScope','courseMonth'].forEach(key=>delete this.globalData[key]);
    if(typeof getCurrentPages==='function')getCurrentPages().forEach(page=>{if(page.resetMemberView)page.resetMemberView();});
  },
  logout: function () {
    invalidateSession();
    setToken('');
    clearPending();
    this.clearMemberState();
    this.globalData.loginTask = null;
    this.globalData.pendingToken = '';
    this.globalData.openid = '';
    this.globalData.pendingProfile = null;
    this.globalData.state = null;
    this.globalData.ready = false;
  }
});
