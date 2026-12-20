const app=()=>getApp();
function setTab(selected){const pages=getCurrentPages();const cur=pages[pages.length-1];if(cur&&cur.getTabBar&&cur.getTabBar())cur.getTabBar().setData({selected:selected});}
function pickUrl(data){return (data&&(data.url||data.path))||'';}
function resolveMediaUrl(value){
  if(!value)return '';
  const text=String(value);
  if(/^(https?:|wxfile:|data:)/i.test(text))return text;
  const {currentBaseUrl}=require('../config/env');
  const base=currentBaseUrl();
  const origin=base.replace(/\/api\/?$/,'');
  if(text.indexOf('/api/')===0)return origin+text;
  if(text.indexOf('api/')===0)return origin+'/'+text;
  return origin+'/api/files/public/'+(text.split('/').pop()||'');
}
function mediaUrl(path,url){if(url)return resolveMediaUrl(url);if(!path)return '';return resolveMediaUrl(path);}
function toast(title,options){require('./toast').show(String(title||''),options);}
module.exports={app,setTab,pickUrl,mediaUrl,resolveMediaUrl,toast};
