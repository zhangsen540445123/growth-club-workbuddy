const { request, getToken, setToken } = require('./request');

const PENDING_TOKEN_KEY = 'gcw_pending_token';
const PENDING_OPENID_KEY = 'gcw_pending_openid';
const PENDING_PROFILE_KEY = 'gcw_pending_profile';

function readStorage(key) {
  try {
    const value = wx.getStorageSync(key);
    return value === undefined || value === null ? '' : value;
  } catch (e) {
    return '';
  }
}

function writeStorage(key, value) {
  try {
    if (value === undefined || value === null || value === '') {
      wx.removeStorageSync(key);
    } else {
      wx.setStorageSync(key, value);
    }
  } catch (e) {}
}

function currentApp() {
  try {
    return getApp();
  } catch (e) {
    return null;
  }
}

function storePending(login, profile) {
  const pendingToken = (login && login.pendingToken) || '';
  const openid = (login && login.openid) || '';
  writeStorage(PENDING_TOKEN_KEY, pendingToken);
  writeStorage(PENDING_OPENID_KEY, openid);
  writeStorage(PENDING_PROFILE_KEY, profile || '');
  const app = currentApp();
  if (app && app.globalData) {
    app.globalData.pendingToken = pendingToken;
    app.globalData.openid = openid;
    app.globalData.pendingProfile = profile || null;
  }
}

function getPending() {
  const app = currentApp();
  const globalData = app && app.globalData ? app.globalData : {};
  const storedProfile = readStorage(PENDING_PROFILE_KEY);
  return {
    pendingToken: globalData.pendingToken || readStorage(PENDING_TOKEN_KEY) || '',
    openid: globalData.openid || readStorage(PENDING_OPENID_KEY) || '',
    profile: globalData.pendingProfile || (storedProfile && typeof storedProfile === 'object' ? storedProfile : null)
  };
}

function clearPending() {
  writeStorage(PENDING_TOKEN_KEY, '');
  writeStorage(PENDING_OPENID_KEY, '');
  writeStorage(PENDING_PROFILE_KEY, '');
  const app = currentApp();
  if (app && app.globalData) {
    app.globalData.pendingToken = '';
    app.globalData.openid = '';
    app.globalData.pendingProfile = null;
  }
}

function showWechatAuthModal() {
  return new Promise(function (resolve, reject) {
    wx.showModal({
      title: '微信授权说明',
      content: '为了登录并展示你的成长档案，需要获取你的微信头像和昵称；完成手机号授权后才能认领会员身份。这些信息仅用于登录和资料展示。',
      confirmText: '同意授权',
      cancelText: '暂不授权',
      confirmColor: '#3B5436',
      success: function (res) {
        resolve(!!(res && res.confirm));
      },
      fail: function () {
        const error = new Error('无法打开微信授权说明，请重试。');
        error.code = 'auth_modal_failed';
        reject(error);
      }
    });
  });
}

function getWechatProfile() {
  return new Promise(function (resolve, reject) {
    if (typeof wx.getUserProfile !== 'function') {
      resolve({});
      return;
    }
    wx.getUserProfile({
      desc: '用于登录和展示资料',
      success: function (res) {
        resolve(res && res.userInfo ? res.userInfo : {});
      },
      fail: function (err) {
        const message = String((err && err.errMsg) || '');
        if (/auth deny|auth denied|cancel/i.test(message)) {
          const error = new Error('需要授权微信资料才能登录。');
          error.code = 'auth_denied';
          reject(error);
          return;
        }
        // 旧版本、隐私协议或受限环境无法弹出资料授权时，仍保留微信登录；
        // 登录后的成长档案页会通过 chooseAvatar / type="nickname" 继续获取头像昵称。
        resolve({});
      }
    });
  });
}

function getWxCode() {
  return new Promise(function (resolve, reject) {
    wx.login({
      success: function (res) {
        if (res && res.code) {
          resolve(res.code);
          return;
        }
        const error = new Error('微信登录失败，请重试。');
        error.code = 'wechat_login_failed';
        reject(error);
      },
      fail: function () {
        const error = new Error('微信登录失败，请检查网络。');
        error.code = 'wechat_login_failed';
        reject(error);
      }
    });
  });
}

function loginByWechat() {
  let profile = {};
  return showWechatAuthModal().then(function (confirmed) {
    if (!confirmed) {
      const error = new Error('已取消微信授权');
      error.code = 'auth_cancelled';
      throw error;
    }
    return getWechatProfile();
  }).then(function (userInfo) {
    profile = userInfo || {};
    return getWxCode();
  }).then(function (code) {
    return request('/auth/wechat/login', {
      method: 'POST',
      data: {
        code: code,
        nickName: profile.nickName || '',
        avatarUrl: profile.avatarUrl || ''
      }
    });
  }).then(function (login) {
    if (login && login.token) {
      setToken(login.token);
      clearPending();
      return request('/member/state').then(function (state) {
        return { token: login.token, login: login, state: state };
      });
    }
    if (login && login.requiresPhone) {
      storePending(login, profile);
      return { requiresPhone: true, login: login, profile: profile };
    }
    const error = new Error('登录响应异常，请稍后重试。');
    error.code = 'wechat_login_failed';
    throw error;
  });
}

function ensureLogin(force) {
  if (force) {
    return loginByWechat();
  }
  if (getToken()) {
    return request('/member/state').then(function (state) {
      return { token: getToken(), state: state };
    }).catch(function (err) {
      if (err && (err.status === 401 || err.code === 'login_required')) {
        setToken('');
        clearPending();
        return { requiresLogin: true };
      }
      throw err;
    });
  }
  const pending = getPending();
  if (pending.pendingToken) {
    return Promise.resolve({ requiresPhone: true, login: pending, profile: pending.profile });
  }
  return Promise.resolve({ requiresLogin: true });
}

function showPhoneAuthRequiredModal(content) {
  wx.showModal({
    title: '需要授权手机号',
    content: content || '会员身份需要手机号完成认领，请点击“授权手机号并认领会员”继续。',
    showCancel: false,
    confirmText: '知道了'
  });
}

function handlePhoneAuthFailure(detail, content) {
  const message = String((detail && detail.errMsg) || '');
  // 用户主动拒绝/取消时给出明确说明；微信平台自身弹窗时不再重复弹模态框。
  if (/user\s*deny|user\s*cancel|auth\s*deny|cancel/i.test(message)) {
    showPhoneAuthRequiredModal(content);
    return;
  }
  const title = /验证|verify/i.test(message) ? '请先验证微信手机号' : '手机号授权失败，请重试';
  wx.showToast({ title: title, icon: 'none', duration: 2500 });
}

function bindPhone(phoneCode) {
  const pending = getPending();
  if (!pending.pendingToken) {
    const error = new Error('微信登录已过期，请重新登录。');
    error.code = 'invalid_input';
    return Promise.reject(error);
  }
  return request('/auth/wechat/phone', {
    method: 'POST',
    data: { pendingToken: pending.pendingToken, phoneCode: phoneCode }
  }).then(function (login) {
    if (!login || !login.token) {
      const error = new Error('登录响应异常，请稍后重试。');
      error.code = 'wechat_login_failed';
      throw error;
    }
    setToken(login.token);
    clearPending();
    return request('/member/state').then(function (state) {
      return { login: login, state: state };
    });
  });
}

module.exports = {
  ensureLogin,
  loginByWechat,
  bindPhone,
  handlePhoneAuthFailure,
  getPending,
  storePending,
  clearPending,
  showWechatAuthModal,
  getWechatProfile
};
