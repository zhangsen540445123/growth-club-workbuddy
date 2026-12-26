const {request,getToken}=require('../../services/request');
const {toast}=require('../../utils/errorMap');
const artwork=require('../../utils/share-image');
function moreItems(post,state){
  const st=state||{},p=post||{},uid=(st.profile||{}).userId,permissions=(st.identity||{}).permissions||((st.enums||{}).permissions||{}).mine||{},own=!!uid&&(String(p.owner)===String(uid)||p.name==='我'),items=[];
  if(own&&p.kind!=='official'){items.push({action:p.task!==null&&p.task!==undefined?'assignment':'edit',icon:'pen',label:'编辑'},{action:'delete',icon:'trash',label:'删除'});}
  if(permissions.pin_post)items.push({action:'pinned',icon:'pin',label:p.pinned?'取消置顶':'置顶'});
  if(permissions.feature_post)items.push({action:'featured',icon:'star',label:p.featured?'取消精选':'精选'});
  if(permissions.moderate_post)items.push({action:'hidden',icon:'hide',label:p.hidden?'恢复显示':'隐藏'},{action:'tag',icon:'tag',label:'管理标签'});
  if(!p.private)items.push({action:'share',icon:'share',label:'分享'},{action:'link',icon:'link',label:'复制链接（仅内部）'});
  return items;
}
Component({behaviors:[require('../../behaviors/appearance')],
  properties:{show:{type:Boolean,value:false},mode:{type:String,value:'more'},post:{type:Object,value:{}},state:{type:Object,value:{}}},
  data:{screen:'more',items:[],title:'更多',tags:[],tagIndex:0,hint:'',saving:false,imagePath:'',canvasWidth:750,canvasHeight:800},
  observers:{'show,mode,post,state':function(show,mode,post,state){
    if(!show){this.opened=false;this.generation=(this.generation||0)+1;return;}
    const p=post||{},reset=!this.opened||this.postId!==p.id||this.openMode!==mode;this.opened=true;this.postId=p.id;this.openMode=mode;
    const data={items:moreItems(p,state),hint:p.private?'私人记录仅自己可见，不提供分享和外链。':p.name==='我'?'这是你自己的记录，可二次编辑或删除。对外分享请生成图片。':'对外分享请用图片；链接只有成长会内部成员能打开。'};
    if(reset)Object.assign(data,{screen:mode,title:mode==='share'?'分享':'更多',saving:false,imagePath:''});
    this.setData(data);
  }},
  methods:{
    noop:function(){},close:function(){if(!this.data.saving)this.triggerEvent('close');},
    select:function(e){
      if(this.data.saving)return;const action=e.currentTarget.dataset.action,p=this.data.post;
      if(['edit','assignment','delete'].includes(action)){this.triggerEvent('action',{action:action,post:p});return;}
      if(action==='share'){this.setData({screen:'share',title:'分享'});return;}
      if(action==='link')return this.copyLink();
      if(action==='image')return this.makeImage();
      if(action==='tag'){
        const en=this.data.state.enums||{},tags=(en.postTags||[]).concat((en.categories||[]).filter(t=>!['全部','精选'].includes(t))).filter((t,i,a)=>a.indexOf(t)===i);
        this.setData({tags:tags,tagIndex:Math.max(0,tags.indexOf(p.tag)),screen:'tag',title:'管理标签'});return;
      }
      if(['pinned','featured','hidden'].includes(action)){const patch={};patch[action]=!p[action];this.moderate(patch);}
    },
    tagChange:function(e){this.setData({tagIndex:Number(e.detail.value)});},saveTag:function(){const tag=this.data.tags[this.data.tagIndex];if(tag)this.moderate({tag:tag});},
    moderate:function(patch){
      if(this.data.saving)return;const that=this;this.setData({saving:true});
      return request('/member/posts/'+this.data.post.id+'/moderation',{method:'POST',data:patch}).then(function(){that.triggerEvent('done');toast('已更新');}).catch(toast).then(function(){that.setData({saving:false});});
    },
    copyLink:function(){
      if(this.data.post.private)return toast('私人记录不能生成外链');
      if(this.data.saving)return;const that=this,token=getToken(),id=this.data.post.id;let envVersion='release';
      try{envVersion=wx.getAccountInfoSync().miniProgram.envVersion||'release';}catch(e){}
      this.setData({saving:true});
      return request('/member/posts/'+id+'/link',{method:'POST',data:{envVersion:envVersion}}).then(function(r){
        if(token!==getToken()||!that.data.show||id!==that.data.post.id)return;
        return new Promise(function(resolve,reject){wx.setClipboardData({data:r.url,success:function(){toast('链接已复制，仅成长会会员可查看');resolve();},fail:reject});});
      }).catch(toast).then(function(){that.setData({saving:false});});
    },
    makeImage:function(){
      if(this.data.saving)return;if(this.data.post.private)return toast('私人记录不能生成分享图');
      const that=this,token=getToken(),generation=this.generation=(this.generation||0)+1;
      this.setData({saving:true,screen:'image',title:'分享长图',imagePath:''});
      return request('/member/posts/'+this.data.post.id).then(function(post){
        if(post.private)throw Error('私人记录不能生成分享图');
        if(token!==getToken()||generation!==that.generation)return;
        return new Promise(function(resolve,reject){
          that.createSelectorQuery().select('#share-canvas').fields({node:true,size:true}).exec(function(rows){
            try{
              const canvas=rows&&rows[0]&&rows[0].node;if(!canvas)throw Error('图片画布未就绪，请重试');
              const ctx=canvas.getContext('2d'),plan=artwork.layout(ctx,post);
              if(plan.height>16000)throw Error('内容太长，暂时无法生成单张图片，请分段分享');
              canvas.width=plan.width;canvas.height=plan.height;
              that.setData({canvasWidth:plan.width,canvasHeight:plan.height});artwork.draw(ctx,post,that.data.state,plan,require('../../services/appearance').snapshot());
              wx.canvasToTempFilePath({canvas:canvas,width:plan.width,height:plan.height,destWidth:plan.width,destHeight:plan.height,fileType:'png',success:function(r){
                if(token===getToken()&&generation===that.generation)that.setData({imagePath:r.tempFilePath});resolve();
              },fail:reject},that);
            }catch(e){reject(e);}
          });
        });
      }).catch(toast).then(function(){if(generation===that.generation)that.setData({saving:false});});
    },
    saveImage:function(){if(this.data.imagePath)wx.saveImageToPhotosAlbum({filePath:this.data.imagePath,success:function(){toast('图片已保存');},fail:toast});},
    sendImage:function(){if(!this.data.imagePath)return;if(wx.showShareImageMenu)wx.showShareImageMenu({path:this.data.imagePath,fail:toast});else this.saveImage();}
  }
});
