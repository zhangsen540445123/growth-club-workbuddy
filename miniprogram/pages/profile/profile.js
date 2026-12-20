const app = () => getApp();
const { request, upload } = require('../../services/request');
const { bindPhone, handlePhoneAuthFailure } = require('../../services/auth');
const { toast } = require('../../utils/errorMap');
const { mediaUrl } = require('../../utils/page');

function maskPhone(phone) {
  const value = String(phone || '');
  return /^1\d{10}$/.test(value) ? value.slice(0, 3) + '****' + value.slice(7) : value;
}

Page({
  data: {
    bound: false,
    pending: false,
    loginBusy: false,
    state: {},
    profile: {},
    memberNo: '',
    displayName: '',
    avatarUrl: '',
    avatarPreview: '',
    phoneDisplay: '',
    phoneBound: false,
    letter: '',
    vision: '',
    visionImage: '',
    goals: ['', '', '', '', '', '', '', '', ''],
    reviewList: []
  },
  back: function () { wx.navigateBack(); },
  profileUpdated: function () { this.load(); },
  onShow: function () {
    const that = this;
    app().globalData.profileTarget = true;
    wx.switchTab({
      url: '/pages/mine/mine',
      fail: function () {
        delete app().globalData.profileTarget;
        that.load();
      }
    });
  },
  load: function () {
    const that = this;
    app().login(false).then(function (res) {
      if (res && res.requiresPhone) {
        that.setData({ bound: false, pending: true, loginBusy: false });
        return;
      }
      if (res && res.requiresLogin) {
        that.setData({ bound: false, pending: false, loginBusy: false });
        return;
      }
      const st = app().globalData.state || {};
      const profile = st.profile || {};
      const reviews = st.reviews || {};
      const goals = (st.goals || []).slice(0, 9);
      while (goals.length < 9) goals.push('');
      that.setData({
        bound: true,
        pending: false,
        loginBusy: false,
        state: st,
        profile: profile,
        memberNo: profile.memberNo || profile.member_no || '',
        displayName: profile.displayName || '',
        avatarUrl: mediaUrl('', profile.avatarUrl) || mediaUrl(profile.avatar || ''),
        avatarPreview: '',
        phoneDisplay: maskPhone(profile.contact),
        phoneBound: !!profile.contact,
        letter: st.letter || '',
        vision: (st.vision || '').indexOf('shared/') === 0 ? '' : (st.vision || ''),
        visionImage: (st.vision || '').indexOf('shared/') === 0 ? mediaUrl(st.vision) : '',
        goals: goals,
        reviewList: Object.keys(reviews).sort().reverse().map(function (w) {
          return { week: w, visibility: reviews[w].visibility || 'private' };
        })
      });
    }).catch(function (e) {
      that.setData({ loginBusy: false });
      toast(e);
    });
  },
  login: function () {
    const that = this;
    if (this.data.loginBusy) return;
    this.setData({ loginBusy: true });
    app().login(true).then(function (res) {
      that.setData({ loginBusy: false });
      if (res && res.requiresPhone) {
        that.setData({ bound: false, pending: true });
        wx.showToast({ title: '微信授权成功，请继续授权手机号', icon: 'none', duration: 2500 });
        return;
      }
      if (res && res.requiresLogin) {
        that.setData({ bound: false, pending: false });
        return;
      }
      that.load();
      wx.showToast({ title: '登录成功', icon: 'success' });
    }).catch(function (e) {
      that.setData({ loginBusy: false });
      if (e && e.code === 'auth_cancelled') {
        wx.showToast({ title: '已取消微信授权', icon: 'none' });
        return;
      }
      if (e && e.code === 'membership_required') {
        that.setData({ bound: false, pending: true });
        return;
      }
      toast(e);
    });
  },
  getPhone: function (e) {
    const that = this;
    const detail = e.detail || {};
    if (!detail.code) {
      handlePhoneAuthFailure(detail);
      return;
    }
    wx.showLoading({ title: '认领会员中...' });
    bindPhone(detail.code).then(function (r) {
      wx.hideLoading();
      that.setData({ pending: false });
      if (r && r.state) {
        app().globalData.state = r.state;
        require('../../utils/identityStore').cacheState(r.state);
      }
      that.load();
      wx.showToast({ title: '登录成功', icon: 'success' });
    }).catch(function (err) {
      wx.hideLoading();
      toast(err);
    });
  },
  nameInput: function (e) {
    this.setData({ displayName: e.detail.value });
  },
  letterInput: function (e) {
    this.setData({ letter: e.detail.value });
  },
  visionInput: function (e) {
    this.setData({ vision: e.detail.value });
  },
  goalInput: function (e) {
    const g = this.data.goals.slice();
    g[e.currentTarget.dataset.i] = e.detail.value;
    this.setData({ goals: g });
  },
  avatarChanged: function (e) {
    const p = e.detail && e.detail.path;
    if (!p) return;
    const that = this;
    if (e.detail.url) this.setData({ avatarPreview: mediaUrl('', e.detail.url) });
    wx.showLoading({ title: '保存头像中...' });
    request('/member/profile/avatar', { method: 'POST', data: { path: p } }).then(function (r) {
      wx.hideLoading();
      if (r && r.avatarUrl) that.setData({ avatarPreview: mediaUrl('', r.avatarUrl) });
      toast('头像已更新');
      return app().refreshState();
    }).then(function () {
      that.load();
    }).catch(function (err) {
      wx.hideLoading();
      toast(err);
    });
  },
  chooseWechatAvatar: function (e) {
    const tempPath = e.detail && e.detail.avatarUrl;
    if (!tempPath) return;
    const that = this;
    this.setData({ avatarPreview: tempPath });
    wx.showLoading({ title: '上传头像中...' });
    upload('/files/upload', tempPath, { visibility: 'public' }).then(function (file) {
      return request('/member/profile/avatar', { method: 'POST', data: { path: file.path } });
    }).then(function (r) {
      wx.hideLoading();
      if (r && r.avatarUrl) that.setData({ avatarPreview: mediaUrl('', r.avatarUrl) });
      toast('头像已更新');
      return app().refreshState();
    }).then(function () {
      that.load();
    }).catch(function (err) {
      wx.hideLoading();
      toast(err);
    });
  },
  updatePhone: function (e) {
    const detail = e.detail || {};
    if (!detail.code) {
      handlePhoneAuthFailure(detail, '请授权微信绑定的手机号后再继续。');
      return;
    }
    const that = this;
    wx.showLoading({ title: '获取手机号中...' });
    request('/member/profile/phone', { method: 'POST', data: { phoneCode: detail.code } }).then(function () {
      return app().refreshState();
    }).then(function () {
      wx.hideLoading();
      toast('手机号已更新');
      that.load();
    }).catch(function (err) {
      wx.hideLoading();
      toast(err);
    });
  },
  visionImageChanged: function (e) {
    this.setData({ visionImage: (e.detail && e.detail.path) || '', vision: '' });
  },
  saveProfile: function () {
    const that = this;
    request('/member/profile', { method: 'POST', data: { displayName: this.data.displayName } }).then(function () {
      toast('已保存');
      that.load();
    }).catch(toast);
  },
  saveArchive: function (kind, value) {
    const that = this;
    request('/member/archive', { method: 'POST', data: { kind: kind, value: value } }).then(function (r) {
      if (r && r.points) toast('生长值 +' + r.points);
      else toast('已保存');
      that.load();
    }).catch(toast);
  },
  saveLetter: function () {
    this.saveArchive('letter', this.data.letter);
  },
  saveVision: function () {
    this.saveArchive('vision', this.data.visionImage || this.data.vision);
  },
  saveGoals: function () {
    this.saveArchive('goals', this.data.goals);
  }
});
