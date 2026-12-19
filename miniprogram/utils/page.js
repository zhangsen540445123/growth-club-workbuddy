const app=()=>getApp();
function setTab(selected){const pages=getCurrentPages();const cur=pages[pages.length-1];if(cur&&cur.getTabBar&&cur.getTabBar())cur.getTabBar().setData({selected:selected});}
function pickUrl(data){return (data&&(data.url||data.path))||'';}
function mediaUrl(path,url){if(url)return url;if(!path)return '';const {currentBaseUrl}=require('../config/env');const base=currentBaseUrl();if(/^https?:\/\//.test(path))return path;return base.replace(/\/api$/,'')+'/api/files/public/'+(String(path).split('/').pop()||'');}
function toast(title){wx.showToast({title:String(title||'').slice(0,18),icon:'none',duration:2200});}
module.exports={app,setTab,pickUrl,mediaUrl,toast};
