const {fitImage}=require('../../utils/image-size');
const {isLong}=require('../../utils/date');
const {mediaUrl}=require('../../utils/page');
const images=require('../../services/member-image');

function replyDraft(value){
  return value&&typeof value==='object'
    ?{replyDraft:String(value.body||''),toName:String(value.toName||'')}
    :{replyDraft:String(value||''),toName:''};
}

Component({
  behaviors:[require('../../behaviors/appearance')],
  properties:{post:{type:Object,value:{}},selfId:{type:String,value:''},displayName:{type:String,value:'我'},courses:{type:Array,value:[]},liked:{type:Boolean,value:false},saved:{type:Boolean,value:false},draft:{type:null,value:''},reset:{type:Number,value:0}},
  data:{expanded:false,long:false,replyDraft:'',toName:'',replyOpen:false,replyFocus:false,image:'',imageWidth:0,imageHeight:0,imageFailed:false,canEdit:false,author:'',avatar:'',avatarText:'',dateText:'',courseTitle:''},
  pageLifetimes:{hide:function(){this.closeReply();}},
  lifetimes:{detached:function(){this.replyGeneration=(this.replyGeneration||0)+1;this.imageSource='';}},
  observers:{
    'post,selfId,displayName,courses,draft':function(post,selfId,displayName,courses,draft){
      const p=post||{},own=p.name==='我',author=own?displayName:p.name||'会员',date=String(p.createdAt||'').slice(0,10);
      const key=String(selfId||'')+':'+String(p.id||'');
      const c=(courses||[]).find(function(c){return String(c.id)===String(p.task);});
      const src=mediaUrl(p.image_path,p.image||p.imageUrl);
      const patch={long:isLong(p.body),image:src,canEdit:!!selfId&&(String(p.owner)===String(selfId)||own)&&p.kind!=='official',author:author,avatar:mediaUrl(p.ownerAvatar,p.ownerAvatarUrl),avatarText:String(author||'会').slice(-1),dateText:date,courseTitle:c&&c.title||p.courseTitle||p.title||''};
      const incoming=replyDraft(draft),draftKey=JSON.stringify(incoming);
      const owner=String(selfId||''),ownerChanged=this.replyOwner!==undefined&&this.replyOwner!==owner;
      this.replyOwner=owner;
      if(this.replyKey!==key){
        this.replyKey=key;this.replyGeneration=(this.replyGeneration||0)+1;
        Object.assign(patch,{expanded:false,replyOpen:false,replyFocus:false},ownerChanged?replyDraft(''):incoming);
      }else if(this.incomingDraftKey!==draftKey){
        Object.assign(patch,incoming);
      }
      this.incomingDraftKey=draftKey;
      if(p.private){patch.replyOpen=false;patch.replyFocus=false;}
      const imageChanged=src!==this.imageSource;this.imageSource=src;
      if(imageChanged)Object.assign(patch,{imageFailed:false,imageWidth:0,imageHeight:0});
      if(images.protectedUrl(src))patch.image=imageChanged?'':this.data.image;
      this.setData(patch);
      if(imageChanged&&images.protectedUrl(src))images.load(src).then(url=>{if(this.imageSource===src)this.setData({image:url});}).catch(()=>{if(this.imageSource===src)this.setData({image:src,imageFailed:true});});
    },
    reset:function(value){
      // WeChat data observers pass current values only, not the previous value.
      const previous=this.replyResetValue;
      this.replyResetValue=Number(value)||0;
      if(previous===undefined||this.replyResetValue<=previous)return;
      this.replyGeneration=(this.replyGeneration||0)+1;
      this.setData({replyDraft:'',toName:'',replyOpen:false,replyFocus:false});
    }
  },
  methods:{
    imageError:function(e){if(e&&e.currentTarget&&e.currentTarget.dataset.src&&e.currentTarget.dataset.src!==this.data.image)return;this.setData({imageFailed:true});},
    imageLoad:function(e){const that=this,src=this.data.image,detail=e.detail||{};if(e.currentTarget&&e.currentTarget.dataset.src&&e.currentTarget.dataset.src!==src)return;this.createSelectorQuery().select('.preview-frame').boundingClientRect(function(rect){if(!rect||that.data.image!==src)return;const size=fitImage(detail.width,detail.height,rect.width);that.setData({imageWidth:size.width,imageHeight:size.height,imageFailed:false});}).exec();},
    toggleFold:function(){this.setData({expanded:!this.data.expanded});},
    persistReply:function(){this.triggerEvent('replydraft',{postId:this.data.post.id,body:this.data.replyDraft,toName:this.data.toName});},
    inputReply:function(e){
      // A native input may emit one last event after it is removed on account/page changes.
      if(!this.data.replyOpen)return;
      this.setData({replyDraft:e.detail.value});this.persistReply();
    },
    focusReply:function(e){
      if(this.data.post.private)return;
      const r=e&&e.currentTarget&&e.currentTarget.dataset.item;
      const toName=r?r.name||'':this.data.toName;
      const generation=this.replyGeneration=(this.replyGeneration||0)+1,that=this;
      this.setData({toName:toName,replyOpen:true,replyFocus:false},function(){
        if(that.replyGeneration===generation&&that.data.replyOpen)that.setData({replyFocus:true});
      });
      this.persistReply();
    },
    clearReplyTarget:function(){this.setData({toName:''});this.persistReply();},
    closeReply:function(){
      this.replyGeneration=(this.replyGeneration||0)+1;
      if(this.data.replyOpen||this.data.replyFocus)this.setData({replyOpen:false,replyFocus:false});
    },
    blurReply:function(){if(this.data.replyFocus)this.setData({replyFocus:false});},
    preview:function(){if(this.data.image)wx.previewImage({urls:[this.data.image]});},
    emit:function(e){this.triggerEvent('action',{action:e.currentTarget.dataset.action,post:this.data.post,id:e.currentTarget.dataset.id,body:this.data.replyDraft,toName:this.data.toName});}
  }
});
