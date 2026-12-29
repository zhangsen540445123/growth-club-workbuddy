const {getToken}=require('./request');
const {currentBaseUrl}=require('../config/env');
const {mediaUrl}=require('../utils/page');
let entries=new Map();
function protectedUrl(value){const url=mediaUrl(value),base=currentBaseUrl().replace(/\/$/,'');return url.indexOf(base+'/files/')===0?url:'';}
function load(value){
  const source=protectedUrl(value);if(!source)return Promise.resolve(value||'');
  const url=source.replace('/files/public/','/files/');
  const token=getToken();if(!token)return Promise.reject(new Error('请先验证会员身份'));
  const key=token+'|'+url;
  if(entries.has(key))return entries.get(key);
  const task=new Promise((resolve,reject)=>wx.downloadFile({url,header:{Authorization:'Bearer '+token},timeout:30000,success:r=>{
    if(token!==getToken())return reject(new Error('登录状态已变化'));
    if(r.statusCode===200&&r.tempFilePath)resolve(r.tempFilePath);else reject(new Error('图片读取失败'));
  },fail:()=>reject(new Error('图片读取失败'))})).catch(e=>{if(entries.get(key)===task)entries.delete(key);throw e;});
  if(entries.size>=120)entries.delete(entries.keys().next().value);
  entries.set(key,task);return task;
}
function clear(){entries=new Map();}
module.exports={load,clear,protectedUrl};
