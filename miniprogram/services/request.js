const { currentBaseUrl } = require('../config/env');
function tokenKey(){return 'gcw_token';}
function getToken(){try{return wx.getStorageSync(tokenKey())||'';}catch(e){return '';}}
function setToken(token){try{token?wx.setStorageSync(tokenKey(),token):wx.removeStorageSync(tokenKey());}catch(e){}}
function request(path, options){
  options=options||{};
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
        if(res.statusCode>=200&&res.statusCode<300&&body.code===200){resolve(body.data);return;}
        const err=new Error(body.message||('请求失败（'+res.statusCode+'）'));
        err.code=body.errorCode||res.statusCode; err.status=res.statusCode;
        if(res.statusCode===401&&header.Authorization==='Bearer '+getToken()){setToken('');}
        reject(err);
      },
      fail: function(e){const err=new Error('网络连接失败，请检查网络后重试。');err.code='network';reject(err);}
    });
  });
}
function upload(path,filePath,formData){
  return new Promise(function(resolve,reject){
    wx.uploadFile({url:currentBaseUrl()+path,filePath:filePath,name:'file',formData:formData||{},
      header:{'Authorization':getToken()?'Bearer '+getToken():''},
      success:function(res){try{const body=JSON.parse(res.data||'{}');if(res.statusCode>=200&&res.statusCode<300&&body.code===200)resolve(body.data);else{const e=new Error(body.message||'上传失败');e.code=body.errorCode;reject(e);}}catch(e){reject(new Error('上传响应格式错误'));}},
      fail:function(){reject(new Error('网络连接失败，请检查网络后重试。'));}
    });
  });
}
module.exports={request,upload,getToken,setToken};
