const {request,getToken}=require('../../services/request');
const {toast}=require('../../utils/errorMap');
const store=require('../../utils/identityStore');
const {loadArchiveImage,invalidateArchiveImage}=require('../../services/archive-image');
function owner(state){const p=(state||{}).profile||{};return p.userId||p.user_id||'';}

module.exports=Behavior({
  data:{letter:'',vision:'',visionLocalPath:'',visionFileName:'',visionPreview:'',visionLoadFailed:false},
  lifetimes:{detached:function(){this.letterSequence=(this.letterSequence||0)+1;}},
  observers:{
    screen:function(screen){if(screen!=='letter')this.letterSequence=(this.letterSequence||0)+1;},
    state:function(state){
      const id=owner(state);
      if(this.letterOwner!==undefined&&this.letterOwner!==id){
        this.letterSequence=(this.letterSequence||0)+1;
        this.setData({letter:'',vision:'',visionLocalPath:'',visionFileName:'',visionPreview:'',visionLoadFailed:false,saving:false});
        if(this.data.screen==='letter')this.openLetterArchive();
      }
      this.letterOwner=id;
    }
  },
  methods:{
    openLetterArchive:function(){
      this.letterSequence=(this.letterSequence||0)+1;
      const current=getApp().globalData.state;
      const state=current&&owner(current)===owner(this.data.state)?current:this.data.state||{};
      this.setData({letter:state.letter||'',vision:state.vision||'',visionLocalPath:'',visionFileName:'',visionPreview:'',visionLoadFailed:false,saving:false});
      return this.loadLetterImage();
    },
    loadLetterImage:function(){
      const that=this,sequence=this.letterSequence,token=getToken(),path=this.data.vision;
      if(this.data.visionLoadFailed)invalidateArchiveImage();
      this.setData({visionLoadFailed:false});
      return loadArchiveImage(path).then(function(url){
        if(sequence===that.letterSequence&&token===getToken()&&path===that.data.vision)that.setData({visionPreview:url});
      }).catch(function(){if(sequence===that.letterSequence&&token===getToken()&&path===that.data.vision&&!that.data.visionLocalPath)that.setData({visionLoadFailed:true});});
    },
    letterImageError:function(){invalidateArchiveImage();this.setData({visionPreview:'',visionLoadFailed:true});},
    inputLetter:function(e){if(!this.data.saving)this.setData({letter:e.detail.value});},
    visionChanged:function(e){
      if(this.data.saving)return;
      this.setData({vision:e.detail.path||'',visionLocalPath:e.detail.localPath||'',visionFileName:e.detail.fileName||'',visionPreview:e.detail.url||'',visionLoadFailed:false});
    },
    saveLetterArchive:function(){
      if(this.data.saving)return;
      const that=this,app=getApp(),sequence=this.letterSequence,token=getToken(),uid=owner(this.data.state),letter=this.data.letter;
      const uploader=this.selectComponent&&this.selectComponent('#vision-uploader');
      if(uploader&&uploader.data.busy)return toast('图片处理中，请稍后保存');
      let saved=false;
      function current(){return sequence===that.letterSequence&&token===getToken()&&uid===owner(app.globalData.state)&&that.data.screen==='letter';}
      this.setData({saving:true});
      return Promise.resolve().then(function(){
        if(uploader)return uploader.uploadPending();
        if(that.data.visionLocalPath)throw new Error('图片尚未就绪，请重新选择');
        return {path:that.data.vision};
      }).then(function(file){
        if(!current())return;
        const path=file&&file.path||'';
        if(that.data.visionLocalPath&&!path)throw new Error('图片上传失败，请重新选择');
        that.setData({vision:path,visionLocalPath:'',visionFileName:''});
        return request('/member/archive/letter',{method:'POST',data:{letter:letter,vision:path}}).then(function(result){
          if(!current())return;
          saved=true;
          const state=app.globalData.state;
          state.letter=result.letter;state.vision=result.vision;
          store.cacheState(state);
          if(app.invalidateRefresh)app.invalidateRefresh();
          return app.refreshState().then(function(fresh){
            if(!current())return;
            if(!fresh)throw new Error('档案刷新失败');
            that.setData({saving:false});that.triggerEvent('done',result);that.close();toast('已保存');
          });
        });
      }).catch(function(error){if(current())toast(saved?'档案已保存，刷新失败，请重新打开确认':error);}).then(function(){if(current())that.setData({saving:false});});
    }
  }
});
