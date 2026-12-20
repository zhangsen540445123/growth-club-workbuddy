const DRAFT_PREFIX='gcw:drafts:';
function uid(){try{const s=wx.getStorageSync('gcw_state_cache')||{};return (s.profile&&s.profile.userId)||s.profile&&s.profile.user_id||'anon';}catch(e){return 'anon';}}
function readDrafts(){try{return wx.getStorageSync(DRAFT_PREFIX+uid())||{};}catch(e){return {};}}
function writeDraft(key,value){const d=readDrafts();d[key]=value;try{wx.setStorageSync(DRAFT_PREFIX+uid(),d);}catch(e){}}
function clearDraft(key){const d=readDrafts();delete d[key];try{wx.setStorageSync(DRAFT_PREFIX+uid(),d);}catch(e){}}
function clearAll(){try{const keys=wx.getStorageInfoSync().keys||[];keys.forEach(function(k){if(k.indexOf(DRAFT_PREFIX)===0)wx.removeStorageSync(k);});}catch(e){}}
function cacheState(state){try{wx.setStorageSync('gcw_state_cache',state||{});}catch(e){}}
function cachedState(){try{return wx.getStorageSync('gcw_state_cache')||null;}catch(e){return null;}}
function clearCachedState(){try{wx.removeStorageSync('gcw_state_cache');}catch(e){}}
module.exports={readDrafts,writeDraft,clearDraft,clearAll,cacheState,cachedState,clearCachedState};
