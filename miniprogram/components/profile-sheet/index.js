const { request } = require('../../services/request');
const { toast } = require('../../utils/errorMap');
const { mediaUrl } = require('../../utils/page');
const { handlePhoneAuthFailure } = require('../../services/auth');
const {membership}=require('../../utils/membership');
const identityStore = require('../../utils/identityStore');

Component({behaviors:[require('../../behaviors/appearance')],
  properties: { show: { type: Boolean, value: false }, state: { type: Object, value: {} } },
  data: { name: '', avatar: '', initial: '我', avatarPath: '', avatarLocalPath: '', avatarFileName: '', phone: '', role: '会员', saving: false,staff:false,canSetTag:false,memberYear:'',joinedYear:'',memberYears:'',displayTag:'',customTag:'',ornament:null,badgeEnabled:true },
  observers: {
    'show,state': function (show, st) {
      if (!show) { this._wasShown = false; return; }
      const p = (st || {}).profile || {}, uid = p.userId || p.user_id || '';
      const reset = !this._wasShown || uid !== this._editUserId;
      this._wasShown = true;
      this._editUserId = uid;
      this.syncProfile(st, reset);
    }
  },
  methods: {
    noop: function () {},
    close: function () { if (!this.data.saving) this.triggerEvent('close'); },
    syncProfile: function (st, reset) {
      const p = (st || {}).profile || {}, labels = ((st || {}).enums || {}).roleLabels || {}, data = membership(st);
      Object.assign(data, {
        membershipMethod:p.membershipMethod||'',
        phone: String(p.contact || '').replace(/^(\d{3})\d{4}(\d{4})$/, '$1****$2'),
        role: labels[p.role] || '会员'
      });
      if (reset) {
        Object.assign(data, {
          name: p.displayName || p.display_name || '我', initial: String(p.displayName || p.display_name || '我').slice(-1),
          avatar: mediaUrl(p.avatar, p.avatarUrl), avatarPath: '', avatarLocalPath: '', avatarFileName: '',
          badgeEnabled: !((st || {}).feedBadge || {}).hide
        });
      } else if (data.canSetTag) {
        delete data.customTag;
      }
      this.setData(data);
    },
    nameInput: function (e) { if (!this.data.saving) this.setData({ name: e.detail.value, initial: String(e.detail.value || '我').slice(-1) }); },
    tagInput: function (e) { if (!this.data.saving && this.data.canSetTag) this.setData({ customTag: e.detail.value }); },
    badgeChange: function (e) { if (!this.data.saving) this.setData({ badgeEnabled: !!e.detail.value }); },
    refresh: function () {
      const that = this;
      const app = getApp();
      if (app.invalidateRefresh) app.invalidateRefresh();
      return app.refreshState().then(function (state) { that.triggerEvent('done'); return state; });
    },
    chooseAvatar: function (e) {
      const path = (e.detail || {}).avatarUrl;
      if (path && !this.data.saving) this.setData({ avatar: path, avatarPath: '', avatarLocalPath: path, avatarFileName: '微信头像' });
    },
    avatarChanged: function (e) {
      if (!this.data.saving) this.setData({ avatarPath: e.detail.path || '', avatarLocalPath: e.detail.localPath || '', avatarFileName: e.detail.fileName || '', avatar: e.detail.url || this.data.avatar });
    },
    saveProfile: function () {
      if (this.data.saving) return;
      const name = String(this.data.name || '').trim();
      if (!name || name.length > 30) return toast('昵称需填写 1 至 30 个字符');
      const that = this, app = getApp(), uid = this._editUserId;
      const payload = { displayName: name, hideFeedBadge: !this.data.badgeEnabled };
      if (this.data.canSetTag) payload.tag = this.data.customTag;
      const hasAvatar = !!(this.data.avatarLocalPath || this.data.avatarPath);
      const uploader = this.selectComponent && this.selectComponent('#profile-uploader');
      if (uploader && uploader.data.busy) return toast('图片处理中，请稍后保存');
      let saved = false;
      function sameUser() { return (((app.globalData.state || {}).profile || {}).userId || ((app.globalData.state || {}).profile || {}).user_id || '') === uid; }
      this.setData({ saving: true });
      return Promise.resolve().then(function () {
        if (!hasAvatar) return null;
        if (uploader) return uploader.uploadPending();
        if (that.data.avatarLocalPath) throw new Error('头像尚未就绪，请重新选择图片');
        return { path: that.data.avatarPath };
      }).then(function (file) {
        if (!sameUser()) throw new Error('登录身份已变化，请重新打开资料');
        if (hasAvatar) {
          if (!file || !file.path) throw new Error('头像上传失败，请重新选择图片');
          payload.avatarPath = file.path;
          that.setData({ avatarPath: file.path, avatarLocalPath: '', avatarFileName: '', avatar: mediaUrl(file.path, file.url) || that.data.avatar });
        }
        return request('/member/profile', { method: 'POST', data: payload });
      }).then(function (result) {
        if (!sameUser()) throw new Error('登录身份已变化，请重新打开资料');
        saved = true;
        const state = app.globalData.state, profile = state.profile;
        profile.displayName = result.display_name || name;
        if (result.avatar !== undefined) { profile.avatar = result.avatar; profile.avatarUrl = mediaUrl(result.avatar, result.avatarUrl); that.setData({ avatar: profile.avatarUrl }); }
        if (result.customTag !== undefined) profile.customTag = result.customTag;
        if (result.displayTag !== undefined) profile.displayTag = result.displayTag;
        if (state.identity) {
          state.identity.name = profile.displayName;
          if (result.customTag !== undefined) state.identity.customTag = result.customTag;
          if (result.displayTag !== undefined) state.identity.displayTag = result.displayTag;
        }
        if (result.feedBadge) state.feedBadge = result.feedBadge;
        identityStore.cacheState(state);
        if (app.invalidateRefresh) app.invalidateRefresh();
        return app.refreshState();
      }).then(function (state) {
        if (!sameUser()) throw new Error('登录身份已变化，请重新打开资料');
        if (!state) throw new Error('资料刷新失败');
        that.syncProfile(state, true);
        that.triggerEvent('done');
        toast('资料已保存');
      }).catch(function (error) {
        toast(saved && sameUser() ? '资料已保存，刷新失败，请重新打开资料确认' : error);
      }).then(function () { that.setData({ saving: false }); });
    },
    updatePhone: function (e) {
      if (this.data.saving) return;
      const d = e.detail || {}, that = this;
      if (!d.code) return handlePhoneAuthFailure(d, '请授权微信绑定的手机号后再继续。');
      request('/member/profile/phone', { method: 'POST', data: { phoneCode: d.code } })
        .then(function () { toast('手机号已更新'); return that.refresh(); }).catch(toast);
    },
    logout: function () {
      const that = this;
      wx.showModal({ title: '退出登录', content: '退出后将清除本机草稿，确定继续吗？', success: function (r) {
        if (r.confirm) { getApp().logout(); that.close(); wx.reLaunch({ url: '/pages/index/index' }); }
      } });
    }
  }
});
