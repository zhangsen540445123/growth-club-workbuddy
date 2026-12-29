const auth=require('../../services/auth');
const store=require('../../utils/identityStore');
Page({
  behaviors:[require('../../behaviors/appearance')],
  data:{loggedIn:false,busy:false,checking:false,phoneVerified:false,reason:'',message:'',privacyRequired:false},
  onShow:function(){this.active=true;const turn=this.turn=(this.turn||0)+1;this.setData({busy:false,message:''});this.load(turn);this.checkPrivacy(turn);},
  onHide:function(){this.active=false;this.turn=(this.turn||0)+1;},
  onUnload:function(){this.active=false;this.turn=(this.turn||0)+1;},
  current:function(turn){return this.active&&turn===this.turn;},
  checkPrivacy:function(turn){if(typeof wx.getPrivacySetting==='function')wx.getPrivacySetting({success:r=>{if(this.current(turn))this.setData({privacyRequired:!!r.needAuthorization});}});},
  agreePrivacy:function(){this.setData({privacyRequired:false});},
  openPrivacy:function(){auth.openPrivacy();},
  load:async function(turn){
    this.setData({checking:true});
    const p=auth.getPending();this.setData({loggedIn:!!p.pendingToken,phoneVerified:!!(p.profile||{}).phoneVerified,reason:(p.profile||{}).memberReason||''});
    try{const r=await getApp().login(false);if(!this.current(turn))return;if(r&&r.state)return this.finish(r.state);this.applyPending();}
    catch(_){if(this.current(turn))this.setData({message:'身份状态暂时无法更新，你可以稍后重试或返回继续浏览。'});}
    finally{if(this.current(turn))this.setData({checking:false});}
  },
  applyPending:function(){const p=auth.getPending();this.setData({loggedIn:!!p.pendingToken,phoneVerified:!!(p.profile||{}).phoneVerified,reason:(p.profile||{}).memberReason||''});},
  login:async function(){if(this.data.busy||this.data.checking)return;const turn=this.turn;this.setData({busy:true,message:''});try{const r=await getApp().login(true);if(!this.current(turn))return;if(r.state)return this.finish(r.state);this.applyPending();wx.showToast({title:'登录成功',icon:'success'});}catch(e){if(this.current(turn))this.setData({message:e.code==='stale_session'?'身份已变化，请重新进入验证页。':e.message});}finally{if(this.current(turn))this.setData({busy:false});}},
  getPhone:async function(event){
    if(this.data.busy||this.data.checking)return;
    const detail=event.detail||{};
    if(!detail.code){if(!/deny|cancel/i.test(detail.errMsg||''))this.setData({message:'暂时无法获取手机号，你可以稍后重试或返回继续浏览。'});return;}
    const turn=this.turn;this.setData({busy:true,message:''});
    try{const result=await auth.bindPhone(detail.code);if(this.current(turn))this.finish(result.state);}
    catch(e){
      if(!this.current(turn))return;
      try{await auth.refreshPending();}catch(_){}
      if(!this.current(turn))return;
      this.applyPending();this.setData({message:e.code==='not_registered'?'手机号已验证，但未匹配会员名册。请核对报名手机号或联系运营。':e.code==='membership_required'?'会员身份受限，请联系运营核对。':e.code==='login_required'||e.status===401?'微信登录已过期，请重新登录。':e.message});
    }finally{if(this.current(turn))this.setData({busy:false});}
  },
  finish:function(state){const app=getApp();app.invalidateRefresh();app.globalData.state=state;app.globalData.ready=true;store.cacheState(state);wx.showToast({title:'会员验证成功',icon:'success'});this.back();},
  back:function(){wx.navigateBack({fail:()=>wx.switchTab({url:'/pages/mine/mine'})});}
});
