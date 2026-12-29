const {getToken}=require('./request');
const {currentBaseUrl}=require('../config/env');
const {mediaUrl}=require('../utils/page');
let cached,generation=0;

function loadArchiveImage(path){
  if(!path)return Promise.resolve('');
  const url=mediaUrl(path),base=currentBaseUrl().replace(/\/$/,''),token=getToken();
  const match=url.indexOf(base+'/files/')===0&&url.slice((base+'/files/').length).match(/^(?:public\/)?([a-f0-9]{32})$/i);
  if(!match)return Promise.resolve(url);
  if(!token)return Promise.reject(new Error('请先登录后查看私人图片'));
  const key=base+'|'+token+'|'+match[1];
  if(cached&&cached.key===key)return cached.promise;
  const entry={key:key},turn=generation;
  entry.promise=new Promise(function(resolve,reject){
    wx.downloadFile({url:base+'/files/'+match[1],header:{Authorization:'Bearer '+token},timeout:30000,
      success:function(res){if(turn!==generation||token!==getToken())return reject(new Error('登录状态已变化'));if(res.statusCode===200&&res.tempFilePath)resolve(res.tempFilePath);else reject(new Error('私人图片加载失败'));},
      fail:function(){reject(new Error('私人图片加载失败'));}
    });
  }).catch(function(error){if(cached===entry)cached=null;throw error;});
  cached=entry;
  return entry.promise;
}
function invalidateArchiveImage(){generation++;cached=null;}
module.exports={loadArchiveImage,invalidateArchiveImage};
