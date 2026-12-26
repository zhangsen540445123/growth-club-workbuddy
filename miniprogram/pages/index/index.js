const memberUi=require('../../behaviors/member-ui');
const model=require('../../utils/ui-model');
const {request,getToken}=require('../../services/request');
const {toast}=require('../../utils/errorMap');

Page({
  behaviors:[memberUi],
  data:{pageKey:'home',posts:[],visiblePosts:[],categories:['全部'],filter:'全部',query:'',searchScope:'all',hasMore:false,loadingMore:false,page:1,searching:false},
  onLoad:function(q){if(q&&/^\d+$/.test(q.post||''))getApp().globalData.postTarget=q.post;},
  onShow:function(){const tb=this.getTabBar&&this.getTabBar();if(tb)tb.setData({selected:'home'});this.loadMember();},
  onPullDownRefresh:function(){
    if(this.pullRefreshTask)return this.pullRefreshTask;
    const that=this;
    this.pullRefreshTask=Promise.resolve().then(function(){return that.refresh();}).catch(toast).finally(function(){
      that.pullRefreshTask=null;
      wx.stopPullDownRefresh();
    });
    return this.pullRefreshTask;
  },
  applyState:function(st){
    const cfg=st.config||{},posts=st.posts||[],total=Number(st.postsTotal===undefined?posts.length:st.postsTotal),app=getApp();
    const uid=String((st.profile||{}).userId||'');
    if(this.remoteUser!==uid){this.remoteUser=uid;this.searchResults=[];this.searchSequence=(this.searchSequence||0)+1;this.focusedPost=null;this.setData({query:'',searching:false});}
    this.setData({posts:posts,categories:cfg.categories&&cfg.categories.length?cfg.categories:['全部','我要报喜','作业打卡','年度目标','周复盘','精选'],hasMore:total>posts.length,page:Math.max(1,Math.ceil(posts.length/30))});
    if(app.globalData.squareSearch!==undefined){const q=app.globalData.squareSearch,scope=app.globalData.squareSearchScope;delete app.globalData.squareSearch;delete app.globalData.squareSearchScope;if(scope==='current')this.searchCurrent(q);else this.searchAll(q);}
    else if(this.data.query&&this.data.searchScope!=='current')this.searchAll(this.data.query,true);
    else this.updatePosts();
    if(app.globalData.postTarget){const target=app.globalData.postTarget;delete app.globalData.postTarget;this.locatePost(target);}
  },
  updatePosts:function(target){
    let posts=this.data.query&&this.data.searchScope!=='current'?model.square(this.searchResults||[],this.data.filter,''):model.square(this.data.posts,this.data.filter,this.data.query);
    if(this.focusedPost&&!this.data.query&&!posts.some(p=>String(p.id)===String(this.focusedPost.id)))posts=[this.focusedPost].concat(posts);
    this.setData({visiblePosts:posts},function(){
      if(!target||!posts.some(p=>String(p.id)===String(target)))return;
      const card=this.selectComponent('#post-card-'+target);if(card)card.setData({expanded:true});
      wx.pageScrollTo({selector:'#post-card-'+target,duration:0});
    });
  },
  searchCurrent:function(query){
    this.searchSequence=(this.searchSequence||0)+1;this.locateSequence=(this.locateSequence||0)+1;
    this.focusedPost=null;this.searchResults=[];
    this.setData({query:String(query||'').trim(),searchScope:'current',filter:'全部',searching:false});this.updatePosts();
  },
  searchAll:function(query,quiet){
    const q=String(query||'').trim(),that=this,token=getToken(),seq=this.searchSequence=(this.searchSequence||0)+1;
    this.locateSequence=(this.locateSequence||0)+1;
    this.focusedPost=null;if(!quiet)this.searchResults=[];
    this.setData({query:q,searchScope:'all',filter:quiet?this.data.filter:'全部',searching:!!q});this.updatePosts();
    if(!q){this.searchResults=[];this.updatePosts();return Promise.resolve();}
    return request('/member/posts/search?q='+encodeURIComponent(q)+'&limit=50').then(function(r){
      if(seq!==that.searchSequence||token!==getToken())return;
      that.searchResults=r.items||[];that.setData({searching:false});that.updatePosts();
      if(!quiet)toast(that.searchResults.length?'全库找到 '+that.searchResults.length+' 条相关动态':'没有找到相关历史动态');
    }).catch(function(e){if(seq!==that.searchSequence||token!==getToken())return;that.setData({searching:false});if(!quiet)toast(e);});
  },
  locatePost:function(id){
    if(!/^\d+$/.test(String(id)))return;
    const that=this,token=getToken(),seq=this.locateSequence=(this.locateSequence||0)+1;
    return request('/member/posts/'+id).then(function(p){
      if(token!==getToken()||seq!==that.locateSequence)return;
      that.searchSequence=(that.searchSequence||0)+1;that.focusedPost=p;
      that.setData({query:'',filter:'全部',searching:false});that.updatePosts(id);
    }).catch(function(e){if(token===getToken()&&seq===that.locateSequence)toast(e);});
  },
  filterPosts:function(e){this.focusedPost=null;this.setData({filter:e.currentTarget.dataset.cat});this.updatePosts();},
  clearSearch:function(){this.searchSequence=(this.searchSequence||0)+1;this.locateSequence=(this.locateSequence||0)+1;this.searchResults=[];this.setData({query:'',searching:false});this.updatePosts();},
  loadMore:function(){
    if(this.data.loadingMore)return;
    const that=this;this.setData({loadingMore:true});
    request('/member/posts?page='+(this.data.page+1)+'&size=30').then(function(r){
      const known={};that.data.posts.forEach(function(p){known[p.id]=1;});
      const posts=that.data.posts.concat((r.items||[]).filter(function(p){return !known[p.id];}));
      getApp().globalData.state.posts=posts;getApp().globalData.state.postsTotal=r.total;
      that.setData({posts:posts,page:that.data.page+1,hasMore:!!r.hasMore});that.updatePosts();
    }).catch(toast).then(function(){that.setData({loadingMore:false});});
  },
  goCourses:function(){getApp().globalData.courseMonth=this.data.month;wx.switchTab({url:'/pages/courses/courses'});}
});
