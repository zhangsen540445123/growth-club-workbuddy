const memberUi=require('../../behaviors/member-ui');
const share=require('../../utils/native-share');
const {mediaUrl}=require('../../utils/page');
const {membership}=require('../../utils/membership');
const {getToken}=require('../../services/request');
const {loadArchiveImage,invalidateArchiveImage}=require('../../services/archive-image');
const {openGoalsMiniProgram}=require('../../utils/goal-mini-program');
Page({behaviors:[require('../../behaviors/appearance'),memberUi],
  data:{pageKey:'mine',profile:{},avatarUrl:'',roleLabel:'会员',myTab:'动态',myTabs:['动态','成就','档案'],myFilter:'我的动态',myFilters:['我的动态','我的作业','我的收藏'],stats:[],achievements:[],visiblePosts:[],archives:[{key:'letter',icon:'mail',name:'五年后的信'},{key:'goals',icon:'grid',name:'年度目标九宫格'},{key:'history',icon:'book',name:'我的周复盘'}]},
  onShow:function(){share.enable(false);const tb=this.getTabBar&&this.getTabBar();if(tb)tb.setData({selected:'mine'});this.loadMember();},
  onShareAppMessage:function(e){return share.postEvent(e,this.data)||share.home();},
  applyState:function(st){
    const p=st.profile||{},mine=(st.posts||[]).filter(function(p){return p.name==='我';}),roles=(st.enums||{}).roleLabels||{},g=st.game||{},cfg=st.config||{},badges=(g.badges||[]).length,boxes=(g.boxes||[]).length;
    const achievements=[{key:'growth',icon:'star',name:'获得勋章',note:'共 '+badges+' 枚成长徽章'},{key:'growth',icon:'spark',name:'生长值',note:'累计 '+this.data.score+' · 记录参与，不排名'},{key:'feedback',icon:'chat',name:'他人反馈 / 成长反馈',note:'收到 '+(cfg.feedbackHistory||[]).length+' 条团队反馈'},{key:'rights',icon:'heart',name:'我的会员权益',note:'身份与权益说明'}];
    if(boxes)achievements.splice(2,0,{key:'box',icon:'spark',name:'成长盲盒',note:boxes+' 个待开启'});
    this.setData(Object.assign({profile:p,avatarUrl:mediaUrl(p.avatar,p.avatarUrl),roleLabel:roles[p.role]||'会员',achievements:achievements,stats:[{label:'动态',value:mine.length},{label:'获赞',value:mine.reduce(function(n,p){return n+(Number(p.likes)||0);},0)},{label:'精选',value:mine.filter(function(p){return p.featured;}).length},{label:'生长值',value:this.data.score}]},membership(st)));
    this.updatePosts();if(getApp().globalData.profileTarget){delete getApp().globalData.profileTarget;this.openProfile();}
    this.updateArchiveBackground(st);
  },
  updateArchiveBackground:function(st){
    const profile=st.profile||{},key=(profile.userId||profile.user_id||'')+'|'+getToken()+'|'+(st.vision||'');
    if(this.archiveBackgroundKey===key)return;
    this.archiveBackgroundKey=key;
    this.setData({archiveBackground:''});
    const that=this;
    loadArchiveImage(st.vision).then(function(url){if(that.archiveBackgroundKey===key)that.setData({archiveBackground:url});}).catch(function(){if(that.archiveBackgroundKey===key)that.archiveBackgroundKey='';});
  },
  archiveBackgroundError:function(){invalidateArchiveImage();this.archiveBackgroundKey='';this.setData({archiveBackground:''});},
  updatePosts:function(){const filter=this.data.myFilter,saved=this.data.savedMap;this.setData({visiblePosts:(this.data.state.posts||[]).filter(function(p){return filter==='我的收藏'?saved[p.id]:p.name==='我'&&(filter!=='我的作业'||p.tag==='作业打卡');})});},
  changeTab:function(e){this.setData({myTab:e.currentTarget.dataset.tab});},
  changeFilter:function(e){this.setData({myFilter:e.currentTarget.dataset.filter});this.updatePosts();},
  openProfile:function(){this.openPanel('profile');},
  openArchive:function(e){const key=e.currentTarget.dataset.key;if(key==='goals'&&this.data.bound)return openGoalsMiniProgram();return this.openPanel(key);},
  openAchievement:function(e){this.openPanel(e.currentTarget.dataset.key);}
});
