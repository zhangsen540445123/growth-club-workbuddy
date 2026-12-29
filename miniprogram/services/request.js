const { currentBaseUrl } = require('../config/env');
function tokenKey(){return 'gcw_token';}
function getToken(){try{return wx.getStorageSync(tokenKey())||'';}catch(e){return '';}}
let sessionVersion=0;
function getSessionVersion(){return sessionVersion;}
function invalidateSession(){sessionVersion++;}
function setToken(token){if(getToken()!==(token||''))invalidateSession();try{token?wx.setStorageSync(tokenKey(),token):wx.removeStorageSync(tokenKey());}catch(e){}}
function revokeMember(){setToken('');try{const app=getApp();if(app&&app.clearMemberState)app.clearMemberState();}catch(_){}}
function request(path, options){
  options=options||{};
  const version=getSessionVersion();
  return new Promise(function(resolve,reject){
    const header=Object.assign({'Content-Type':'application/json','Authorization':getToken()?'Bearer '+getToken():''},options.header||{});
    wx.request({
      url: currentBaseUrl()+path,
      method: options.method||'GET',
      data: options.data,
      header: header,
      timeout: options.timeout||30000,
      success: function(res){
        const body=res.data||{};
        if(path.indexOf('/member/')===0&&(version!==getSessionVersion()||header.Authorization!==(getToken()?'Bearer '+getToken():''))){reject(Object.assign(new Error('登录状态已变化'),{code:'stale_session'}));return;}
        if(res.statusCode>=200&&res.statusCode<300&&body.code===200){resolve(body.data);return;}
        const err=new Error(body.message||('请求失败（'+res.statusCode+'）'));
        err.code=body.errorCode||res.statusCode; err.status=res.statusCode;
        if((res.statusCode===401||res.statusCode===403&&(body.errorCode==='membership_required'||body.errorCode==='forbidden'))&&header.Authorization==='Bearer '+getToken()){revokeMember();}
        reject(err);
      },
      fail: function(e){const err=new Error('网络连接失败，请检查网络后重试。');err.code='network';reject(err);}
    });
  });
}
function upload(path,filePath,formData){
  const token=getToken(),version=getSessionVersion();
  return new Promise(function(resolve,reject){
    wx.uploadFile({url:currentBaseUrl()+path,filePath:filePath,name:'file',formData:formData||{},
      header:{'Authorization':token?'Bearer '+token:''},
      success:function(res){if(version!==getSessionVersion()||token!==getToken()){reject(Object.assign(new Error('登录状态已变化'),{code:'stale_session'}));return;}try{const body=JSON.parse(res.data||'{}');if(res.statusCode>=200&&res.statusCode<300&&body.code===200)resolve(body.data);else{const e=new Error(body.message||'上传失败');e.code=body.errorCode;e.status=res.statusCode;if((res.statusCode===401||res.statusCode===403&&body.errorCode==='membership_required')&&token===getToken())revokeMember();reject(e);}}catch(e){reject(new Error('上传响应格式错误'));}},
      fail:function(){reject(new Error('网络连接失败，请检查网络后重试。'));}
    });
  });
}
module.exports={request,upload,getToken,setToken,getSessionVersion,invalidateSession};
