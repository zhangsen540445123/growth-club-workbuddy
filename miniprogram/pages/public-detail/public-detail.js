const contents=require('../../services/public-content');
const share=require('../../utils/native-share');
const {request}=require('../../services/request');
const {selectPlayback}=require('../../services/media-playback');
const {toast}=require('../../utils/errorMap');
Page({
  behaviors:[require('../../behaviors/appearance')],data:{item:null,loading:false,error:'',imageFailed:false},
  onLoad:function(q){this.id=q&&/^\d+$/.test(q.id||'')?q.id:0;this.courseId=q&&/^[1-9]\d*$/.test(q.courseId||'')?q.courseId:0;share.disable();},
  onShow:function(){this.active=true;this.load();},
  // Native sharing can finish after onHide; retain only public ID/title until revalidation.
  onHide:function(){clearTimeout(this.videoRenewTimer);this.active=false;this.sequence=(this.sequence||0)+1;this.setData({item:null,videoUrl:''});},
  onUnload:function(){clearTimeout(this.videoRenewTimer);this.active=false;this.sequence=(this.sequence||0)+1;this.shareArticle=null;},
  onShareAppMessage:function(){return this.courseId&&this.shareArticle?share.publicCourse(this.shareArticle):share.detail(this.shareArticle);},
  onShareTimeline:function(){return this.courseId&&this.shareArticle?{title:this.shareArticle.title,query:'courseId='+this.courseId,imageUrl:'/assets/share-square.png'}:share.detailTimeline(this.shareArticle);},
  onPullDownRefresh:function(){return this.load().finally(()=>wx.stopPullDownRefresh());},
  load:async function(){
    const turn=this.sequence=(this.sequence||0)+1;
    clearTimeout(this.videoRenewTimer);
    this.shareArticle=null;share.disable();
    this.setData({loading:true,error:'',item:null,imageFailed:false,videoUrl:''});
    try{
      const item=this.courseId?await request('/public/courses/'+this.courseId,{header:{Authorization:''}}):await contents.detail(this.id);
      if(this.active&&turn===this.sequence){
        this.shareArticle=share.article(item);
        this.setData({item});
        if(this.shareArticle)share.enable(true);
      }
    }catch(e){if(this.active&&turn===this.sequence)this.setData({error:e.status===404?'内容不存在或已下架':e.message});}
    finally{if(this.active&&turn===this.sequence)this.setData({loading:false});}
  },
  playVideo:async function(){
    if(this.videoLoading||!this.courseId)return;this.videoLoading=true;const turn=this.sequence;
    try{const value=await request('/public/courses/'+this.courseId+'/playback',{header:{Authorization:''}}),descriptor=selectPlayback(value,this.videoPreferredFormat);if(this.active&&turn===this.sequence){this.videoFormat=descriptor.format;this.setData({videoUrl:descriptor.url});clearTimeout(this.videoRenewTimer);const expiry=Date.parse(descriptor.expiresAt||'');if(Number.isFinite(expiry))this.videoRenewTimer=setTimeout(()=>this.playVideo(),Math.max(1000,expiry-Date.now()-60000));}}catch(e){if(this.active&&turn===this.sequence){this.setData({videoUrl:''});toast(e);}}finally{this.videoLoading=false;}
  },
  videoError:function(){clearTimeout(this.videoRenewTimer);this.setData({videoUrl:''});if(this.videoFormat==='m3u8'&&this.videoPreferredFormat!=='mp4'){this.videoPreferredFormat='mp4';this.playVideo();return;}toast('视频播放失败，请重新打开');},
  videoProgress:function(e){this.videoPosition=Math.max(0,Number(e.detail.currentTime)||0);},
  videoMetadata:function(){if(this.videoPosition>0)wx.createVideoContext('public-course-video',this).seek(this.videoPosition);},
  openAttachment:function(e){if(this.attachmentBusy)return;const item=this.data.item||{},file=(item.attachments||[]).find(f=>String(f.id)===String(e.currentTarget.dataset.id));this.attachmentBusy=true;return require('../../services/course-attachments').open(this.courseId,file,true).catch(toast).finally(()=>{this.attachmentBusy=false;});},
  imageError:function(){this.setData({imageFailed:true});}
});
