const share=require('../../utils/native-share');
Page({
  behaviors:[require('../../behaviors/appearance')],data:{type:'all'},
  onLoad:function(q){q=q||{};this.setData({type:q.type==='course'?'course':q.type==='qa'?'qa':'all'});},
  onShow:function(){share.enable(true);},
  onShareAppMessage:function(){return share.list(this.data.type);},
  onShareTimeline:function(){return share.listTimeline(this.data.type);},
  onPullDownRefresh:function(){const browser=this.selectComponent('#browser');return Promise.resolve(browser&&browser.reload()).finally(()=>wx.stopPullDownRefresh());}
});
