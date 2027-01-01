const memberUi=require('../../behaviors/member-ui');
const share=require('../../utils/native-share');
const model=require('../../utils/ui-model');
const {request,getToken}=require('../../services/request');
const {toast}=require('../../utils/errorMap');
const RENDER_BATCH_SIZE=10,API_PAGE_SIZE=30;

Page({behaviors:[require('../../behaviors/appearance'),memberUi],
  data:{pageKey:'home',visiblePosts:[],categories:['全部'],filter:'全部',query:'',searchScope:'all',hasMore:false,loadingMore:false,loadMoreError:false,page:1,searching:false},
  onLoad:function(q){if(q&&/^\d+$/.test(q.post||''))getApp().globalData.postTarget=q.post;},
  onShow:function(){share.enable(false);const tb=this.getTabBar&&this.getTabBar();if(tb)tb.setData({selected:'home'});this.loadMember();},
  onShareAppMessage:function(e){return share.postEvent(e,this.data)||share.home();},
  onPullDownRefresh:function(){return this.pullDownRefresh();},
  onReachBottom:function(){if(this.data.hasMore&&!this.data.loadMoreError)return this.loadMore();},
  applyState:function(st){
    const cfg=st.config||{},posts=st.posts||[],total=Number(st.postsTotal===undefined?posts.length:st.postsTotal),app=getApp();
    const uid=String((st.profile||{}).userId||'');
    if(this.remoteUser!==uid){this.remoteUser=uid;this.searchResults=[];this.searchSequence=(this.searchSequence||0)+1;this.focusedPost=null;this.feedLimit=RENDER_BATCH_SIZE;this.setData({query:'',searching:false});}
    this.feedPosts=posts;this.remoteHasMore=total>posts.length;
    this.setData({categories:cfg.categories&&cfg.categories.length?cfg.categories:['全部','我要报喜','作业打卡','年度目标','周复盘','精选'],page:Math.max(1,Math.ceil(posts.length/API_PAGE_SIZE)),loadMoreError:false});
    if(app.globalData.squareSearch!==undefined){const q=app.globalData.squareSearch,scope=app.globalData.squareSearchScope;delete app.globalData.squareSearch;delete app.globalData.squareSearchScope;if(scope==='current')this.searchCurrent(q);else this.searchAll(q);}
    else if(this.data.query&&this.data.searchScope!=='current')this.searchAll(this.data.query,true);
    else this.updatePosts();
    if(app.globalData.postTarget){const target=app.globalData.postTarget;delete app.globalData.postTarget;this.locatePost(target);}
  },
  updatePosts:function(target,done){
    const globalSearch=this.data.query&&this.data.searchScope!=='current';
    const posts=globalSearch?model.square(this.searchResults||[],this.data.filter,''):model.square(this.feedPosts||[],this.data.filter,this.data.query);
    const limit=this.feedLimit||RENDER_BATCH_SIZE;
    let visible=posts.slice(0,limit);
    if(this.focusedPost&&!this.data.query&&!visible.some(p=>String(p.id)===String(this.focusedPost.id)))visible=[this.focusedPost].concat(visible.slice(0,limit-1));
    this.localHasMore=posts.length>limit;
    this.setData({visiblePosts:visible,hasMore:this.localHasMore||!globalSearch&&!!this.remoteHasMore},function(){
      if(done)done();
      if(!visible.length&&this.data.hasMore&&!this.data.loadMoreError&&!this.data.loadingMore)this.loadMore();
      if(!target||!visible.some(p=>String(p.id)===String(target)))return;
      const card=this.selectComponent('#post-card-'+target);if(card)card.setData({expanded:true});
      wx.pageScrollTo({selector:'#post-card-'+target,duration:0});
    });
  },
  searchCurrent:function(query){
    this.searchSequence=(this.searchSequence||0)+1;this.locateSequence=(this.locateSequence||0)+1;
    this.focusedPost=null;this.searchResults=[];
    this.feedLimit=RENDER_BATCH_SIZE;
    this.setData({query:String(query||'').trim(),searchScope:'current',filter:'全部',searching:false,loadMoreError:false});this.updatePosts();
  },
  searchAll:function(query,quiet){
    const q=String(query||'').trim(),that=this,token=getToken(),seq=this.searchSequence=(this.searchSequence||0)+1;
    this.locateSequence=(this.locateSequence||0)+1;
    this.focusedPost=null;if(!quiet)this.searchResults=[];
    if(!quiet)this.feedLimit=RENDER_BATCH_SIZE;
    this.setData({query:q,searchScope:'all',filter:quiet?this.data.filter:'全部',searching:!!q,loadMoreError:false});this.updatePosts();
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
  filterPosts:function(e){this.focusedPost=null;this.feedLimit=RENDER_BATCH_SIZE;this.setData({filter:e.currentTarget.dataset.cat,loadMoreError:false});this.updatePosts();},
  clearSearch:function(){this.searchSequence=(this.searchSequence||0)+1;this.locateSequence=(this.locateSequence||0)+1;this.searchResults=[];this.feedLimit=RENDER_BATCH_SIZE;this.setData({query:'',searching:false,loadMoreError:false});this.updatePosts();},
  loadMore:function(){
    if(this.data.loadingMore)return;
    if(this.localHasMore){
      this.setData({loadingMore:true,loadMoreError:false});this.feedLimit=(this.feedLimit||RENDER_BATCH_SIZE)+RENDER_BATCH_SIZE;
      return new Promise(resolve=>this.updatePosts(null,()=>{this.setData({loadingMore:false});resolve();}));
    }
    if(!this.remoteHasMore||this.data.query&&this.data.searchScope!=='current')return Promise.resolve();
    const token=getToken(),uid=this.remoteUser,limit=this.feedLimit||RENDER_BATCH_SIZE;
    const nextLimit=this.data.visiblePosts.length<limit?limit:limit+RENDER_BATCH_SIZE;
    const that=this;this.setData({loadingMore:true,loadMoreError:false});
    return request('/member/posts?page='+(this.data.page+1)+'&size='+API_PAGE_SIZE).then(function(r){
      if(token!==getToken()||uid!==that.remoteUser)return;
      const current=that.feedPosts||[],known={};current.forEach(function(p){known[p.id]=1;});
      const posts=current.concat((r.items||[]).filter(function(p){return !known[p.id];}));
      getApp().globalData.state.posts=posts;getApp().globalData.state.postsTotal=r.total;
      that.feedPosts=posts;that.remoteHasMore=!!r.hasMore;that.feedLimit=nextLimit;
      that.setData({page:that.data.page+1});that.updatePosts();
    }).catch(function(e){if(token!==getToken()||uid!==that.remoteUser)return;that.setData({loadMoreError:true});toast(e);}).then(function(){
      that.setData({loadingMore:false});
      if(token===getToken()&&uid===that.remoteUser&&!that.data.loadMoreError&&that.data.hasMore&&that.data.visiblePosts.length<(that.feedLimit||RENDER_BATCH_SIZE))return that.loadMore();
    });
  },
  goCourses:function(){getApp().globalData.courseMonth=this.data.month;wx.switchTab({url:'/pages/courses/courses'});}
});
