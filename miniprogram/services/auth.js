const { request, getToken, setToken } = require('./request');
const { ENV } = require('../config/env');
function ensureLogin(force){
  if(!force && getToken()){
    return request('/member/state').then(function(state){return {token:getToken(), state:state};}).catch(function(err){
      if(err && (err.status===401||err.code==='login_required')) return loginByWechat();
      return {token:getToken(), state:null};
    });
  }
  return loginByWechat();
}
function loginByWechat(){
  return new Promise(function(resolve,reject){
    wx.login({
      success:function(res){
        if(!res.code){reject(new Error('微信登录失败，请重试。'));return;}
        const code = (ENV.mockLogin && (res.code==='mock'||res.code==='')) ? 'mock-openid:dev-'+(wx.getStorageSync('gcw_dev_openid')||(wx.getStorageSync('gcw_dev_openid','dev-1'))) : res.code;
        request('/auth/wechat/login',{method:'POST',data:{code:code}}).then(function(login){
          if(login&&login.token){setToken(login.token);resolve({token:login.token,login:login});return;}
          // Wait for the user to tap the phone authorization button; callers invoke bindPhone().
          getApp().globalData.pendingToken=login.pendingToken;
          getApp().globalData.openid=login.openid;
          resolve({requiresPhone:true,login:login});
        }).catch(reject);
      },
      fail:function(){reject(new Error('微信登录失败，请检查网络。'));}
    });
  });
}
function bindPhone(phoneCode){
  const pendingToken=getApp().globalData.pendingToken||'';
  const payload = (ENV.mockLogin && (!phoneCode || phoneCode.indexOf('mock-phone:')===0)) ? {pendingToken:pendingToken,phoneCode:'mock-phone:13800138000'} : {pendingToken:pendingToken,phoneCode:phoneCode};
  return request('/auth/wechat/phone',{method:'POST',data:payload}).then(function(login){setToken(login.token);getApp().globalData.pendingToken='';return login;});
}
module.exports={ensureLogin,loginByWechat,bindPhone};
