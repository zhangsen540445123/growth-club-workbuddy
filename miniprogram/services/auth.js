const { request, getToken, setToken, getSessionVersion } = require('./request');
const KEYS=['gcw_pending_token','gcw_pending_openid','gcw_pending_profile'];
function app(){try{return getApp();}catch(_){return null;}}
function read(key){try{return wx.getStorageSync(key)||'';}catch(_){return '';}}
function write(key,value){try{if(value)wx.setStorageSync(key,value);else wx.removeStorageSync(key);}catch(_){}}
function storePending(login,profile){
  const p=Object.assign({},profile||{}, {nickName:login.nickName||(profile||{}).nickName||'',avatarUrl:login.avatarUrl||(profile||{}).avatarUrl||'',membershipApplication:login.membershipApplication||(profile||{}).membershipApplication||{},phoneVerified:login.phoneVerified===undefined?!!(profile||{}).phoneVerified:!!login.phoneVerified,memberReason:login.memberReason||(profile||{}).memberReason||'phone_required'});
  write(KEYS[0],login.pendingToken);write(KEYS[1],login.openid);write(KEYS[2],p);
  const a=app();if(a&&a.globalData)Object.assign(a.globalData,{pendingToken:login.pendingToken||'',openid:login.openid||'',pendingProfile:p});
}
function getPending(){const a=app(),g=a&&a.globalData||{};return {pendingToken:g.pendingToken||read(KEYS[0]),openid:g.openid||read(KEYS[1]),profile:g.pendingProfile||read(KEYS[2])||null};}
function clearPending(){KEYS.forEach(k=>write(k,''));const a=app();if(a&&a.globalData)Object.assign(a.globalData,{pendingToken:'',openid:'',pendingProfile:null});}
function publicSession(pending){return {requiresPhone:true,loggedIn:true,login:pending,profile:pending.profile,phoneVerified:!!(pending.profile||{}).phoneVerified,memberReason:(pending.profile||{}).memberReason||'phone_required'};}
function getWxCode(){return new Promise((resolve,reject)=>wx.login({success:r=>r&&r.code?resolve(r.code):reject(new Error('微信登录失败，请重试。')),fail:()=>reject(new Error('微信登录失败，请检查网络。'))}));}
function loginByWechat(){
  const version=getSessionVersion();
  return getWxCode().then(code=>request('/auth/wechat/login',{method:'POST',data:{code}})).then(login=>{
    if(version!==getSessionVersion())throw Object.assign(new Error('登录状态已变化。'),{code:'stale_session'});
    if(login&&login.token){setToken(login.token);clearPending();return request('/member/state').then(state=>({token:login.token,login,state}));}
    if(login&&login.pendingToken){setToken('');storePending(login);return publicSession(getPending());}
    throw new Error('登录响应异常，请稍后重试。');
  });
}
function refreshPending(){
  const p=getPending();if(!p.pendingToken)return Promise.resolve({requiresLogin:true});
  return request('/auth/wechat/status',{method:'POST',data:{pendingToken:p.pendingToken}}).then(status=>{
    if(getPending().pendingToken!==p.pendingToken)throw Object.assign(new Error('登录状态已变化。'),{code:'stale_session'});
    if(status.memberVerified)return loginByWechat();
    storePending(Object.assign({},p,status),p.profile);return publicSession(getPending());
  }).catch(e=>{
    if(getPending().pendingToken!==p.pendingToken)throw Object.assign(new Error('登录状态已变化。'),{code:'stale_session'});
    if(e.status===401){clearPending();return {requiresLogin:true};}
    return publicSession(p);
  });
}
function ensureLogin(force){
  if(force)return loginByWechat();
  if(getToken())return request('/member/state').then(state=>({token:getToken(),state})).catch(e=>{
    if(e.status===401||e.code==='membership_required'||e.code==='forbidden'){setToken('');clearPending();return {requiresLogin:true};}throw e;
  });
  return refreshPending();
}
function handlePhoneAuthFailure(detail){
  const message=String(detail&&detail.errMsg||'');
  if(/deny|cancel/i.test(message))return;
  wx.showToast({title:'暂时无法获取手机号，可返回继续浏览',icon:'none',duration:2500});
}
function bindPhone(phoneCode){
  const p=getPending(),version=getSessionVersion();
  if(!p.pendingToken)return Promise.reject(Object.assign(new Error('微信登录已过期，请重新登录。'),{code:'login_required'}));
  return request('/auth/wechat/phone',{method:'POST',data:{pendingToken:p.pendingToken,phoneCode}}).then(login=>{
    if(version!==getSessionVersion()||p.pendingToken!==getPending().pendingToken)throw Object.assign(new Error('登录状态已变化。'),{code:'stale_session'});
    if(!login||!login.token)throw new Error('验证响应异常，请重试。');
    setToken(login.token);clearPending();return request('/member/state').then(state=>({login,state}));
  });
}
function openPrivacy(){if(typeof wx.openPrivacyContract==='function')wx.openPrivacyContract({fail:()=>wx.showToast({title:'隐私指引暂不可用，请稍后重试',icon:'none'})});else wx.showToast({title:'请升级微信后查看隐私指引',icon:'none'});}
function applicationRequest(path,data){
  const pending=getPending(),version=getSessionVersion();
  if(!pending.pendingToken)return Promise.reject(Object.assign(new Error('请先完成微信登录。'),{code:'login_required'}));
  return request(path,{method:'POST',data:Object.assign({},data,{pendingToken:pending.pendingToken})}).then(result=>{
    if(version!==getSessionVersion()||pending.pendingToken!==getPending().pendingToken)throw Object.assign(new Error('登录状态已变化。'),{code:'stale_session'});
    return result;
  });
}
function getApplication(){return applicationRequest('/auth/wechat/membership-applications/current');}
function submitApplication(data){return applicationRequest('/auth/wechat/membership-applications',data);}
function withdrawApplication(id,version){return applicationRequest('/auth/wechat/membership-applications/'+id+'/withdraw',{version});}
module.exports={ensureLogin,loginByWechat,bindPhone,handlePhoneAuthFailure,getPending,storePending,clearPending,refreshPending,openPrivacy,getApplication,submitApplication,withdrawApplication};
