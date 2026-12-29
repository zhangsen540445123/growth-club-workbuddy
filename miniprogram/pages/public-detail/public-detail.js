const contents=require('../../services/public-content');
Page({
  behaviors:[require('../../behaviors/appearance')],data:{item:null,loading:false,error:'',imageFailed:false},
  onLoad:function(q){this.id=/^\d+$/.test(q.id||'')?q.id:0;},
  onShow:function(){this.active=true;this.load();},
  onHide:function(){this.active=false;this.sequence=(this.sequence||0)+1;this.setData({item:null});},
  onUnload:function(){this.active=false;this.sequence=(this.sequence||0)+1;},
  onPullDownRefresh:function(){return this.load().finally(()=>wx.stopPullDownRefresh());},
  load:async function(){const turn=this.sequence=(this.sequence||0)+1;this.setData({loading:true,error:'',item:null,imageFailed:false});try{const item=await contents.detail(this.id);if(this.active&&turn===this.sequence)this.setData({item});}catch(e){if(this.active&&turn===this.sequence)this.setData({error:e.status===404?'内容不存在或已下架':e.message});}finally{if(this.active&&turn===this.sequence)this.setData({loading:false});}},
  imageError:function(){this.setData({imageFailed:true});}
});
