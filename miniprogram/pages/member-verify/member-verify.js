const auth=require('../../services/auth');
const store=require('../../utils/identityStore');
Page({
  behaviors:[require('../../behaviors/appearance')],
  data:{loggedIn:false,busy:false,checking:false,phoneVerified:false,reason:'',message:'',privacyRequired:false,application:{},applicationHistory:[],applicationForm:false,canApply:true,applicationLoading:false,form:{displayName:'',reason:'',contactHint:''}},
  onShow:function(){this.active=true;const turn=this.turn=(this.turn||0)+1;this.setData({busy:false,message:''});this.load(turn);this.checkPrivacy(turn);},
  onHide:function(){this.active=false;this.turn=(this.turn||0)+1;},
  onUnload:function(){this.active=false;this.turn=(this.turn||0)+1;},
  current:function(turn){return this.active&&turn===this.turn;},
  checkPrivacy:function(turn){if(typeof wx.getPrivacySetting==='function')wx.getPrivacySetting({success:r=>{if(this.current(turn))this.setData({privacyRequired:!!r.needAuthorization});}});},
  agreePrivacy:function(){this.setData({privacyRequired:false});},
  load:async function(turn){
    this.setData({checking:true});
    const p=auth.getPending();this.setData({loggedIn:!!p.pendingToken,phoneVerified:!!(p.profile||{}).phoneVerified,reason:(p.profile||{}).memberReason||''});
    try{const r=await getApp().login(false);if(!this.current(turn))return;if(r&&r.state)return this.finish(r.state);this.applyPending();if(this.data.loggedIn)await this.loadApplication(turn);}
    catch(_){if(this.current(turn))this.setData({message:'身份状态暂时无法更新，你可以稍后重试或返回继续浏览。'});}
    finally{if(this.current(turn))this.setData({checking:false});}
  },
  applyPending:function(){const p=auth.getPending();this.setData({loggedIn:!!p.pendingToken,phoneVerified:!!(p.profile||{}).phoneVerified,reason:(p.profile||{}).memberReason||''});this.prepareApplicationIdentity();},
  login:async function(){if(this.data.busy||this.data.checking)return;const turn=this.turn;this.setData({busy:true,message:''});try{const r=await getApp().login(true);if(!this.current(turn))return;if(r.state)return this.finish(r.state);this.applyPending();await this.loadApplication(turn);wx.showToast({title:'登录成功',icon:'success'});}catch(e){if(this.current(turn))this.setData({message:e.code==='stale_session'?'身份已变化，请重新进入验证页。':e.message});}finally{if(this.current(turn))this.setData({busy:false});}},
  draftKey:function(){const p=auth.getPending();return 'gcw:membership-application:'+require('../../config/env').currentBaseUrl()+':'+(p.openid||'');},
  prepareApplicationIdentity:function(){
    const key=this.draftKey();if(this.formIdentity===key)return;
    this.formIdentity=key;let draft={};try{draft=wx.getStorageSync(key)||{};}catch(_){}
    this.requestKey=draft.requestKey||'';this.hasApplicationDraft=!!(draft.displayName||draft.reason||draft.contactHint);
    this.setData({application:{},applicationHistory:[],applicationForm:false,canApply:false,form:{displayName:draft.displayName||'',reason:draft.reason||'',contactHint:draft.contactHint||''}});
  },
  loadApplication:async function(turn){
    if(!auth.getApplication)return;
    this.prepareApplicationIdentity();
    this.setData({applicationLoading:true});
    try{const r=await auth.getApplication();if(!this.current(turn))return;const a=r.latest||{};
      this.setData({application:a,applicationHistory:r.history||[],canApply:!!r.canApply});
      if(!this.hasApplicationDraft)this.setData({form:{displayName:a.displayName||'',reason:a.reason||'',contactHint:a.contactHint||''}});
      const p=auth.getPending();auth.storePending(Object.assign({},p,{membershipApplication:a}),p.profile);
    }catch(e){if(this.current(turn))this.setData({message:e.message});}finally{if(this.current(turn))this.setData({applicationLoading:false});}
  },
  showApplication:function(){if(this.data.busy||!this.data.canApply||this.data.reason==='membership_restricted')return;this.setData({applicationForm:true,message:''});},
  applicationInput:function(e){const field=e.currentTarget.dataset.field;if(!['displayName','reason','contactHint'].includes(field))return;this.hasApplicationDraft=true;const form=Object.assign({},this.data.form,{[field]:e.detail.value});this.setData({form});try{wx.setStorageSync(this.draftKey(),Object.assign({},form,{requestKey:this.requestKey||''}));}catch(_){}},
  submitApplication:async function(){
    if(this.data.busy||this.data.applicationLoading||!this.data.canApply)return;
    const form={displayName:this.data.form.displayName.trim(),reason:this.data.form.reason.trim(),contactHint:this.data.form.contactHint.trim()};
    if(!form.displayName||Array.from(form.displayName).length>30||!form.reason||Array.from(form.reason).length>1000||Array.from(form.contactHint).length>200){this.setData({message:'请填写姓名和申请理由，并检查字数限制。'});return;}
    this.requestKey=this.requestKey||Date.now().toString(36)+'-'+Math.random().toString(36).slice(2);
    try{wx.setStorageSync(this.draftKey(),Object.assign({},form,{requestKey:this.requestKey}));}catch(_){}
    const turn=this.turn;this.setData({busy:true,message:''});
    try{await auth.submitApplication(Object.assign({},form,{requestKey:this.requestKey}));if(!this.current(turn))return;try{wx.removeStorageSync(this.draftKey());}catch(_){}this.requestKey='';this.setData({applicationForm:false});await this.loadApplication(turn);wx.showToast({title:'申请已提交',icon:'success'});}
    catch(e){if(this.current(turn)){this.setData({message:e.message});if(e.code==='application_conflict')await this.loadApplication(turn);}}
    finally{if(this.current(turn))this.setData({busy:false});}
  },
  withdrawApplication:function(){
    if(this.data.busy||this.data.application.status!=='PENDING')return;
    const turn=this.turn;
    wx.showModal({title:'撤回入会申请',content:'撤回后可以修改资料并重新提交。',confirmText:'确认撤回',success:async r=>{
      if(!r.confirm||!this.current(turn))return;
      this.setData({busy:true,message:''});
      try{await auth.withdrawApplication(this.data.application.id,this.data.application.version);if(this.current(turn)){this.requestKey='';await this.loadApplication(turn);}}
      catch(e){if(this.current(turn))this.setData({message:e.message});}
      finally{if(this.current(turn))this.setData({busy:false});}
    }});
  },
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
