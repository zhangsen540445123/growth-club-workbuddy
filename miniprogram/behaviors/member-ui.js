const {request,getToken}=require('../services/request');
const {toast}=require('../utils/errorMap');
const store=require('../utils/identityStore');
const model=require('../utils/ui-model');
const {nextEventId}=require('../utils/celebration');
function feedCount(badge){const b=badge||{},value=b.total!==undefined&&b.total!==null?b.total:b.count;return Math.max(0,Number(value)||0);}
module.exports=Behavior({
  data:{bound:false,loggedIn:false,phoneVerified:false,authReady:false,pending:false,loginBusy:false,loading:true,state:{notifications:[],config:{notices:[],reviewQuestions:[]}},year:new Date().getFullYear(),month:new Date().getMonth()+1,score:0,unread:false,userId:'',displayName:'我',uiPanel:'',uiCourseId:0,uiPost:{},uiQuestionId:0,drafts:{},replyReset:{},uiQuery:'',rewardInfo:{},allCourses:[],doneMap:{},likedMap:{},savedMap:{},notifications:[],notices:[],monthTitles:{},readingFeed:false},
  methods:{
    loadMember:function(){const that=this,app=getApp(),cached=app.restoreState(),turn=this.loginTurn=(this.loginTurn||0)+1;const p=require('../services/auth').getPending();if(cached)this.acceptLogin({state:cached});else this.acceptLogin(p.pendingToken?{requiresPhone:true,profile:p.profile}:{requiresLogin:true});return app.login(false).then(function(r){if(turn===that.loginTurn)return that.acceptLogin(r);}).catch(function(e){if(turn===that.loginTurn)that.loginFailure(e);});},
    acceptLogin:function(r){if(!r||r.requiresPhone||r.requiresLogin||!(r.state||getApp().globalData.state||{}).profile){const p=(r&&r.profile)||require('../services/auth').getPending().profile||{};this.setData(Object.assign({authReady:true,bound:false,loggedIn:!!(r&&r.requiresPhone),pending:!!(r&&r.requiresPhone),phoneVerified:!!p.phoneVerified,memberReason:p.memberReason||'',publicProfile:p,loading:false,loginBusy:false,uiPanel:'',drafts:{}},model.summary({})));this.syncFeedBadge({});return;}const state=r.state||getApp().globalData.state;this.setData(Object.assign({authReady:true,bound:true,loggedIn:true,pending:false,phoneVerified:true,memberReason:'',loading:false,loginBusy:false,drafts:store.readDrafts()},model.summary(state)));this.syncFeedBadge(state);if(this.applyState)this.applyState(state);if(getApp().statePoller)getApp().statePoller.start();},
    resetMemberView:function(){this.loginTurn=(this.loginTurn||0)+1;this.searchSequence=(this.searchSequence||0)+1;this.locateSequence=(this.locateSequence||0)+1;this.generation=(this.generation||0)+1;this.turn=(this.turn||0)+1;this.archiveBackgroundKey='';this.feedPosts=[];this.searchResults=[];this.focusedPost=null;this.remoteUser='';this.remoteHasMore=false;this.localHasMore=false;if(this.closeVideo)this.closeVideo();if(this.stopVideo)this.stopVideo();this.setData({visiblePosts:[],courses:[],items:[],rounds:[],round:null,item:null,profile:{},avatarUrl:'',archiveBackground:'',achievements:[],stats:[],uiPost:{},uiCourseId:0,uiQuestionId:0,rewardInfo:{},hasMore:false,loadingMore:false,videoUrl:'',videoShow:false,visibleTranscript:[],query:'',drafts:{},replyReset:{}});this.acceptLogin({requiresLogin:true});},
    syncFeedBadge:function(state){const b=(state||{}).feedBadge||{},access=this.data||{},bar=this.getTabBar&&this.getTabBar()||this.selectComponent&&this.selectComponent('#detail-tab-bar');if(bar)bar.setData({feedCount:b.hide?0:feedCount(b),plusDisabled:!access.bound||!access.loggedIn||!access.phoneVerified});if(b.hide)this.setData({unread:false});},
    readFeed:function(){if(this.data.readingFeed)return Promise.resolve();const that=this,app=getApp();this.setData({readingFeed:true});return request('/member/feed/read',{method:'POST'}).then(function(b){if(app.invalidateRefresh)app.invalidateRefresh();const state=app.globalData.state||{};const next=Object.assign({},b,{count:0,total:0});state.feedBadge=next;app.globalData.state=state;store.cacheState(state);that.setData({'state.feedBadge':next,readingFeed:false});that.syncFeedBadge(state);toast('新动态已全部标记已读');}).catch(function(e){that.setData({readingFeed:false});toast(e);});},
    loginFailure:function(e){this.setData({loginBusy:false,loading:false,authReady:true});if(e&&e.code==='stale_session')return;if(!getToken()&&this.data.bound)this.resetMemberView();toast(e);},
    login:function(){if(this.data.loginBusy||this.data.loggedIn)return;const that=this;this.setData({loginBusy:true});return getApp().login(true).then(function(r){that.acceptLogin(r);if(r&&r.requiresLogin)return;wx.showToast({title:'登录成功',icon:'success'});}).catch(function(e){that.loginFailure(e);});},
    getPhone:function(e){const detail=e.detail||{},that=this;if(!detail.code){require('../services/auth').handlePhoneAuthFailure(detail);return;}wx.showLoading({title:'认领会员中...'});require('../services/auth').bindPhone(detail.code).then(function(r){wx.hideLoading();if(r&&r.state){getApp().globalData.state=r.state;store.cacheState(r.state);that.acceptLogin(r);}else that.loadMember();wx.showToast({title:'登录成功',icon:'success'});}).catch(function(err){wx.hideLoading();toast(err);});},
    refresh:function(options){const that=this,app=getApp();if(app.invalidateRefresh)app.invalidateRefresh();return app.refreshState().then(function(st){if(st)that.acceptLogin({state:st});else return that.loadMember();}).catch(function(e){toast(options&&options.afterSubmission?'已提交成功，页面刷新失败，请下拉刷新重试。':e);});},
    pullDownRefresh:function(){
      require('../services/appearance').refresh(true);
      const browser=this.selectComponent&&this.selectComponent('#public-browser');if(!this.data.bound&&browser)return browser.reload().finally(()=>wx.stopPullDownRefresh());
      if(this.pullRefreshTask)return this.pullRefreshTask;
      const that=this;
      this.pullRefreshTask=Promise.resolve().then(function(){return that.refresh();}).catch(toast).finally(function(){
        that.pullRefreshTask=null;
        wx.stopPullDownRefresh();
      });
      return this.pullRefreshTask;
    },
    openPanel:function(panel){if(!this.data.bound)return this.memberPrompt();this.setData({uiPanel:panel});if(panel==='growth')this.refresh();},
    memberPrompt:function(){if(this.memberPromptOpen)return;this.memberPromptOpen=true;const that=this;const reason=this.data.memberReason;wx.showModal({title:'会员专属功能',content:reason==='not_registered'?'手机号已验证，尚未匹配会员名册。请核对报名手机号或联系运营；公开内容可继续浏览。':reason==='membership_restricted'?'当前会员身份受限，请联系运营核对；公开内容可继续浏览。':'发布动态、提交作业和周复盘需要关联会员身份。你也可以暂不验证，继续浏览公开课程和答疑。',cancelText:'暂不验证',confirmText:'去验证',success:function(r){if(r.confirm)that.goVerify();},complete:function(){that.memberPromptOpen=false;}});},
    goVerify:function(){wx.navigateTo({url:'/pages/member-verify/member-verify'});},
    openPrivacy:function(){require('../services/auth').openPrivacy();},
    logout:function(){getApp().logout();this.acceptLogin({requiresLogin:true});},
    openPublicCourses:function(){wx.navigateTo({url:'/pages/public-list/public-list?type=course'});},
    openPublicQa:function(){wx.navigateTo({url:'/pages/public-list/public-list?type=qa'});},
    openPlus:function(){if(!this.data.bound||!this.data.loggedIn||!this.data.phoneVerified)return;this.openPanel('plus');},openGrowth:function(){this.openPanel('growth');},openNotifications:function(){this.openPanel('notifications');},openSearch:function(){if(!this.data.bound)return wx.navigateTo({url:'/pages/public-list/public-list'});this.openPanel('search');},openReview:function(){this.openPanel('review');},openFeedback:function(){this.openPanel('feedback');},openQuestion:function(){this.setData({uiQuestionId:0,uiRoundId:0});this.openPanel('question');},
    overlayVisibility:function(e){const bar=this.getTabBar&&this.getTabBar()||this.selectComponent&&this.selectComponent('#detail-tab-bar');if(bar)bar.setData({overlayOpen:!!(e.detail&&e.detail.open)});},
    openService:function(e){const service=e.currentTarget.dataset.service;if(service==='coach'||service==='group')this.openPanel(service);},
    closeUi:function(){this.setData({uiPanel:''});},showReward:function(r){r=Object.assign({},r||{});if(r.fresh===false)r.points=0;this.setData({rewardInfo:Object.assign({},r,{nonce:r.eventId||nextEventId()})});if(r.points&&!r.celebrate)toast('生长值 +'+r.points);},uiDone:function(e){const r=e&&e.detail;this.closeUi();this.showReward(r);return this.refresh({afterSubmission:!!(r&&r.celebrate)});},
    uiAction:function(e){const d=e.detail||{};if(d.action==='question-form'){this.openQuestion();return;}if(d.action==='posttool')return this.postAction({detail:d.command});if(d.action==='search'){if(this.data.pageKey==='home'){if(d.scope==='current')this.searchCurrent(d.query||'');else this.searchAll(d.query||'');}else{getApp().globalData.squareSearch=d.query||'';getApp().globalData.squareSearchScope=d.scope;wx.switchTab({url:'/pages/index/index'});}}else if(d.action==='course')wx.navigateTo({url:'/pages/course-detail/course-detail?id='+d.id+(d.postId?'&postId='+encodeURIComponent(d.postId):'')});else if(d.action==='question'){getApp().globalData.questionTarget=d.id;wx.switchTab({url:'/pages/qa/qa'});}else if(d.action==='post'){if(this.data.pageKey==='home')this.locatePost(d.id);else{getApp().globalData.postTarget=d.id;wx.switchTab({url:'/pages/index/index'});}}else if(d.action==='refresh')this.refresh();},
    saveReplyDraft:function(e){const d=e.detail;store.writeDraft('reply:'+d.postId,{body:d.body||'',toName:d.toName||''});},
    postAction:function(e){const d=e.detail||{},p=d.post||{},a=d.action,that=this;let action;
      if(a==='qa'){wx.navigateTo({url:'/pages/qa-detail/qa-detail?kind=question&id='+p.qaQuestionId});return;}if(a==='more'||a==='share'){this.setData({uiPost:p,uiPanel:a});return;}
      if(a==='course')return wx.navigateTo({url:'/pages/course-detail/course-detail?id='+p.task});
      if(a==='edit'){this.setData({uiPost:p,uiCourseId:Number(p.task)||0,uiPanel:'edit'});return;}
      if(a==='assignment'){this.setData({uiCourseId:Number(p.task)||0,uiPanel:'assignment'});return;}
      if(a==='delete'){wx.showModal({title:'删除动态',content:'确定删除这条动态吗？删除后不可恢复。',success:function(m){if(m.confirm)request('/member/posts/'+p.id,{method:'DELETE'}).then(function(){that.closeUi();that.refresh();}).catch(toast);}});return;}
      if(a==='delete-reply'){wx.showModal({title:'删除回复',content:'确定删除这条回复吗？',success:function(m){if(m.confirm)request('/member/comments/'+d.id,{method:'DELETE'}).then(function(){that.refresh();}).catch(toast);}});return;}
      if(a==='like')action=request('/member/posts/'+p.id+'/like',{method:'POST'});
      if(a==='bookmark')action=request('/member/posts/'+p.id+'/bookmark',{method:'POST'});
      if(a==='send-reply'){if(!String(d.body||'').trim())return toast('先写下一句鼓励吧');action=request('/member/comments',{method:'POST',data:{postId:p.id,body:d.body,toName:d.toName||null}}).then(function(r){store.clearDraft('reply:'+p.id);const resets=Object.assign({},that.data.replyReset);resets[p.id]=(resets[p.id]||0)+1;that.setData({replyReset:resets,drafts:store.readDrafts()});return r;});}
      if(action)action.then(function(r){that.showReward(r);return that.refresh();}).catch(toast);
    }
  }
});
