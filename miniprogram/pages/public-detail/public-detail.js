const contents=require('../../services/public-content');
const share=require('../../utils/native-share');
Page({
  behaviors:[require('../../behaviors/appearance')],data:{item:null,loading:false,error:'',imageFailed:false},
  onLoad:function(q){this.id=q&&/^\d+$/.test(q.id||'')?q.id:0;share.disable();},
  onShow:function(){this.active=true;this.load();},
  // Native sharing can finish after onHide; retain only public ID/title until revalidation.
  onHide:function(){this.active=false;this.sequence=(this.sequence||0)+1;this.setData({item:null});},
  onUnload:function(){this.active=false;this.sequence=(this.sequence||0)+1;this.shareArticle=null;},
  onShareAppMessage:function(){return share.detail(this.shareArticle);},
  onShareTimeline:function(){return share.detailTimeline(this.shareArticle);},
  onPullDownRefresh:function(){return this.load().finally(()=>wx.stopPullDownRefresh());},
  load:async function(){
    const turn=this.sequence=(this.sequence||0)+1;
    this.shareArticle=null;share.disable();
    this.setData({loading:true,error:'',item:null,imageFailed:false});
    try{
      const item=await contents.detail(this.id);
      if(this.active&&turn===this.sequence){
        this.shareArticle=share.article(item);
        this.setData({item});
        if(this.shareArticle)share.enable(true);
      }
    }catch(e){if(this.active&&turn===this.sequence)this.setData({error:e.status===404?'内容不存在或已下架':e.message});}
    finally{if(this.active&&turn===this.sequence)this.setData({loading:false});}
  },
  imageError:function(){this.setData({imageFailed:true});}
});
