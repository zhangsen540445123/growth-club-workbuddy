Component({
  behaviors:[require('../behaviors/appearance')],
  properties:{overlayOpen:{type:Boolean,value:false},selected:{type:String,value:'home'},plusDisabled:{type:Boolean,value:true}},
  data:{feedCount:0,list:[{key:'home',text:'成长会',icon:'home',size:21,url:'/pages/index/index'},{key:'courses',text:'课程',icon:'book',size:21,url:'/pages/courses/courses'},{key:'plus',text:'',icon:'plus',size:22},{key:'qa',text:'答疑',icon:'chat',size:19,url:'/pages/qa/qa'},{key:'mine',text:'我的',icon:'user',size:21,url:'/pages/mine/mine'}]},
  lifetimes:{attached:function(){this.syncAccess();}},
  pageLifetimes:{show:function(){this.syncAccess();}},
  methods:{
    syncAccess:function(){const pages=getCurrentPages(),cur=pages[pages.length-1],state=cur&&cur.data||{};this.setData({plusDisabled:!state.bound||!state.loggedIn||!state.phoneVerified});},
    onTap:function(e){const key=e.currentTarget.dataset.key;if(key==='plus'){if(this.data.plusDisabled)return;const pages=getCurrentPages(),cur=pages[pages.length-1];if(cur&&cur.openPlus)cur.openPlus();return;}const item=this.data.list.find(function(x){return x.key===key;});if(item)wx.switchTab({url:item.url});}
  }
});
