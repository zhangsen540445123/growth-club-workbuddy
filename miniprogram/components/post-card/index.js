const {isLong}=require('../../utils/date');
Component({
  properties:{post:{type:Object,value:{}},selfId:{type:String,value:''},liked:{type:Boolean,value:false},saved:{type:Boolean,value:false},draft:{type:String,value:''}},
  data:{expanded:false,long:false,replyDraft:'',image:'',canEdit:false},
  observers:{'post,selfId':function(post,selfId){const p=post||{};this.setData({long:isLong(p.body),image:p.image||p.imageUrl||'',canEdit:!!selfId&&(p.owner===selfId||p.name==='我')&&p.kind!=='official'});}},
  methods:{toggleFold:function(){this.setData({expanded:!this.data.expanded});},inputReply:function(e){this.setData({replyDraft:e.detail.value});},preview:function(){if(this.data.image)wx.previewImage({urls:[this.data.image]});},emit:function(e){const a=e.currentTarget.dataset.action;this.triggerEvent('action',{action:a,post:this.data.post,item:e.currentTarget.dataset.item,id:e.currentTarget.dataset.id,body:this.data.replyDraft});if(a==='send-reply'||a==='reply-to')this.triggerEvent('replydraft',{value:''});}}
});