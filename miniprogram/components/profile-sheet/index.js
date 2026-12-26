const { request } = require('../../services/request');
const { toast } = require('../../utils/errorMap');
const { mediaUrl } = require('../../utils/page');
const { saveAvatar: persistAvatar } = require('../../services/avatar');
const { handlePhoneAuthFailure } = require('../../services/auth');
const {membership}=require('../../utils/membership');

Component({behaviors:[require('../../behaviors/appearance')],
  properties: { show: { type: Boolean, value: false }, state: { type: Object, value: {} } },
  data: { name: '', avatar: '', initial: '我', avatarPath: '', phone: '', role: '会员', saving: false, avatarUploading: false,staff:false,memberYear:'',joinedYear:'',memberYears:'',displayTag:'',customTag:'',ornament:null,badgeEnabled:true,tagSaving:false,prefSaving:false },
  observers: {
    'show,state': function (show, st) {
      if (!show) { this._wasShown = false; return; }
      const p = (st || {}).profile || {}, labels = ((st || {}).enums || {}).roleLabels || {};
      const data = {
        name: p.displayName || p.display_name || '我', initial: String(p.displayName || p.display_name || '我').slice(-1),
        phone: String(p.contact || '').replace(/^(\d{3})\d{4}(\d{4})$/, '$1****$2'),
        role: labels[p.role] || '会员'
      };
      Object.assign(data,membership(st),{badgeEnabled:!((st||{}).feedBadge||{}).hide});
      if (!this.data.saving && !this.data.avatarUploading && (!this._wasShown || !this.data.avatarPath)) {
        data.avatarPath = ''; data.avatar = mediaUrl(p.avatar, p.avatarUrl);
      }
      this._wasShown = true;
      this.setData(data);
    }
  },
  methods: {
    noop: function () {},
    close: function () { this.triggerEvent('close'); },
    nameInput: function (e) { this.setData({ name: e.detail.value }); },
    tagInput:function(e){this.setData({customTag:e.detail.value});},
    badgeChange:function(e){this.setData({badgeEnabled:!!e.detail.value});},
    saveTag:function(){
      if(this.data.tagSaving)return;const that=this;this.setData({tagSaving:true});
      return request('/member/profile/tag',{method:'POST',data:{tag:this.data.customTag}}).then(function(){return that.refresh();}).then(function(){toast('对外标签已更新');}).catch(toast).then(function(){that.setData({tagSaving:false});});
    },
    savePreference:function(){
      if(this.data.prefSaving)return;const that=this;this.setData({prefSaving:true});
      return request('/member/feed/preference',{method:'POST',data:{hide:!this.data.badgeEnabled}}).then(function(){return that.refresh();}).then(function(){toast(that.data.badgeEnabled?'已开启新动态红点':'已关闭新动态红点');}).catch(toast).then(function(){that.setData({prefSaving:false});});
    },
    refresh: function () {
      const that = this;
      return getApp().refreshState().then(function () { that.triggerEvent('done'); });
    },
    saveName: function () {
      const that = this;
      request('/member/profile', { method: 'POST', data: { displayName: this.data.name } })
        .then(function () { toast('已保存'); return that.refresh(); }).catch(toast);
    },
    persistSelection: function (selection) {
      if (this.data.saving || this.data.avatarUploading) return;
      const that = this, previous = this._avatarBeforeSelection || this.data.avatar;
      this.setData({ saving: true });
      if (selection.localPath) this.setData({ avatar: selection.localPath });
      return persistAvatar(selection, function (url) { that.setData({ avatar: url, avatarPath: '' }); })
        .then(function () { toast('头像已更新'); that.triggerEvent('done'); })
        .catch(function (error) {
          that.setData({ avatar: error.avatarSaved ? error.avatarUrl : previous });
          toast(error);
        }).then(function () { that._avatarBeforeSelection = ''; that.setData({ saving: false }); });
    },
    chooseAvatar: function (e) {
      const path = (e.detail || {}).avatarUrl;
      if (path) return this.persistSelection({ localPath: path });
    },
    avatarSelected: function (e) {
      this._avatarBeforeSelection = this.data.avatar;
      this.setData({ avatar: e.detail.url, avatarUploading: true });
    },
    avatarUploadFailed: function () {
      this.setData({ avatar: this._avatarBeforeSelection || this.data.avatar, avatarUploading: false });
      this._avatarBeforeSelection = '';
    },
    avatarChanged: function (e) {
      this.setData({ avatarPath: e.detail.path || '', avatar: e.detail.url || this.data.avatar, avatarUploading: false });
    },
    saveAvatar: function () {
      if (!this.data.avatarPath) return toast('请先选择图片');
      return this.persistSelection({ path: this.data.avatarPath });
    },
    updatePhone: function (e) {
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
