const core=require('../utils/appearance-core');
const {currentBaseUrl}=require('../config/env');
const CACHE='gcw_appearance_v1';
let current=core.defaults(),listeners=[],task=null,sequence=0,lastChecked=0,timer=null,initialized=false;
function absolute(url){return url&&url.indexOf('/api/')===0?currentBaseUrl().replace(/\/api\/?$/,'')+url:url;}
function prepare(theme){const result=core.normalize(theme);for(const key of Object.keys(result.assets))result.assets[key]=absolute(result.assets[key]);const colors=result.iconAtlas.split('/').pop().replace(/\.png$/,'').split('-');result.iconAtlas=colors.length===Object.keys(core.contract.iconRoles).length?absolute(result.iconAtlas):'';return result;}
function updateNativeBackground(){
  if(!wx.setBackgroundColor)return;
  try{wx.setBackgroundColor({backgroundColor:current.tokens.bg,backgroundColorTop:current.tokens.bg,backgroundColorBottom:current.tokens.bg});}catch(e){}
}
function notify(){updateNativeBackground();listeners.slice().forEach(fn=>{try{fn(current);}catch(e){console.warn('appearance_subscriber_failed',e&&e.message||'unknown');}});}
function init(){if(initialized)return;initialized=true;try{const cached=wx.getStorageSync(CACHE);if(cached)current=prepare(cached);}catch(e){current=core.defaults();}}
function preload(url){return new Promise((resolve,reject)=>{if(!url)return resolve();let settled=false;const watchdog=setTimeout(()=>{if(!settled){settled=true;reject(new Error('Theme image timeout'));}},5000);wx.getImageInfo({src:url,success:()=>{if(!settled){settled=true;clearTimeout(watchdog);resolve();}},fail:()=>{if(!settled){settled=true;clearTimeout(watchdog);reject(new Error('Theme image unavailable'));}}});});}
function refresh(force){init();if(task)return task;if(!force&&Date.now()-lastChecked<30000)return Promise.resolve(current);lastChecked=Date.now();const ticket=++sequence;
  task=new Promise((resolve,reject)=>wx.request({url:currentBaseUrl()+'/appearance/active',timeout:5000,success:r=>r.statusCode===200&&r.data&&r.data.code===200?resolve(r.data.data):reject(new Error('Theme unavailable')),fail:reject})).then(prepare).then(next=>{if(next.version===current.version&&next.id===current.id&&next.iconAtlas===current.iconAtlas)return current;return Promise.all([...Object.values(next.assets),next.iconAtlas].filter(Boolean).map(preload)).then(()=>{if(ticket===sequence){current=next;try{wx.setStorageSync(CACHE,next);}catch(e){}notify();}return current;});}).catch(()=>current).finally(()=>{task=null;});return task;
}
function subscribe(fn){init();listeners.push(fn);fn(current);return ()=>{listeners=listeners.filter(x=>x!==fn);};}
function start(){init();updateNativeBackground();refresh(false);if(!timer)timer=setInterval(()=>refresh(false),60000);}
function stop(){clearInterval(timer);timer=null;}
function snapshot(){init();return current;}
module.exports={init,start,stop,refresh,subscribe,snapshot,absolute};
