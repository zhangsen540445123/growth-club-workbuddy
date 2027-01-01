const {request,getToken}=require('../../services/request');
const {toast}=require('../../utils/errorMap');
const {monday,ymd}=require('../../utils/date');
const {readDrafts,writeDraft,clearDraft}=require('../../utils/identityStore');
const {createReviewDraftSync}=require('../../utils/review-draft-sync');
const {submissionReward}=require('../../utils/celebration');

Component({behaviors:[require('../../behaviors/appearance')],
  lifetimes:{
    attached:function(){
      const that=this;
      this.reviewSync=createReviewDraftSync(function(payload){
        return request('/member/reviews',{method:'POST',data:payload});
      },getToken,function(status,week){
        if(that.data.week===week)that.setData({reviewDraftStatus:status==='pending'?'正在保存草稿…':status==='saved'?'草稿已同步保存':'草稿已保存在本机，云端同步失败'});
      });
    },
    detached:function(){if(this.reviewSync)this.reviewSync.dispose();}
  },
  properties:{show:{type:Boolean,value:false},mode:{type:String,value:'question'},title:{type:String,value:''},questions:{type:Array,value:[]},state:{type:Object,value:{}},questionId:{type:Number,value:0},reviewWeek:{type:String,value:''}},
  data:{body:'',visLabels:['成长会会员可见','仅授权答疑团队'],visIndex:1,week:'',weekDisplay:'',maxWeek:'',reviewText:'',reviewFocused:false,reviewHintHidden:false,keyboardHeight:0,visibility:'private',revVisLabels:['仅自己可见','分享给成长会伙伴'],activity:[],draftStatus:'内容自动保存为仅本账号可见的草稿',reviewDraftStatus:'自动保存草稿 · 想怎么写都可以',saving:false},
  observers:{
    'show,mode,reviewWeek':function(show,mode,w){
      if(!show){if(this.reviewSync)this.reviewSync.flush();return;}
      this.setData({saving:false,reviewFocused:false,reviewHintHidden:false,keyboardHeight:0});
      if(mode==='question'){
        const d=readDrafts()['question:new']||{};
        this.setData({body:d.body||'',visIndex:d.visibility==='public'?0:1,draftStatus:'内容自动保存为仅本账号可见的草稿'});
      }else if(mode==='answer'){
        const d=readDrafts()['answer:'+this.data.questionId]||{};
        this.setData({body:d.body||''});
      }else if(mode==='review'){this.initReview(w||monday());this.loadTemplate();}
    }
  },
  methods:{
    loadTemplate:function(){
      const token=getToken(),turn=this.templateTurn=(this.templateTurn||0)+1;
      return request('/member/reviews/template').then(items=>{if(turn===this.templateTurn&&token===getToken()&&this.data.show&&this.data.mode==='review'&&Array.isArray(items))this.setData({questions:items});}).catch(()=>{});
    },
    noop:function(){},
    close:function(){if(!this.data.saving)this.triggerEvent('close');},
    history:function(){if(!this.data.saving)this.triggerEvent('history');},
    initReview:function(w){
      if(this.reviewSync)this.reviewSync.flush();
      const drafts=Object.assign({},this.data.state.drafts||{},readDrafts());
      const d=drafts['review:'+w]||(this.data.state.reviews||{})[w]||{};
      const answers=Array.isArray(d.answers)?d.answers:[d.answers||''];
      this.setData({week:w,weekDisplay:String(w).replace(/-/g,'/'),maxWeek:monday(),reviewText:answers.filter(function(a){return a!=null&&String(a).trim();}).join(String.fromCharCode(10,10)),visibility:d.visibility||'private',reviewFocused:false,reviewHintHidden:false,reviewDraftStatus:'自动保存草稿 · 想怎么写都可以'});
      this.loadActivity(w);
    },
    bodyInput:function(e){
      this.setData({body:e.detail.value});
      writeDraft(this.data.mode==='question'?'question:new':'answer:'+this.data.questionId,{body:e.detail.value,visibility:this.data.visIndex?'private':'public'});
      if(this.data.mode==='question')this.setData({draftStatus:'草稿已自动保存'});
    },
    visChange:function(e){
      this.setData({visIndex:Number(e.detail.value)});
      writeDraft('question:new',{body:this.data.body,visibility:this.data.visIndex?'private':'public'});
      this.setData({draftStatus:'草稿已自动保存'});
    },
    weekChange:function(e){
      if(this.data.saving)return;
      const value=e.detail&&e.detail.value;
      if(!value)return;
      const date=new Date(value+'T00:00:00');
      if(isFinite(date.getTime()))this.initReview(monday(date));
    },
    persist:function(){
      const payload={answers:[this.data.reviewText],visibility:this.data.visibility};
      writeDraft('review:'+this.data.week,payload);
      this.setData({reviewDraftStatus:'草稿已保存在本机'});
      if(this.reviewSync)this.reviewSync.schedule(Object.assign({week:this.data.week,draft:true},payload));
    },
    answerInput:function(e){if(this.data.saving)return;this.setData({reviewText:e.detail.value});this.persist();},
    reviewFocus:function(e){this.setData({reviewFocused:true,reviewHintHidden:true,keyboardHeight:Number(e.detail.height)||0});},
    reviewBlur:function(){this.setData({reviewFocused:false,reviewHintHidden:!!this.data.reviewText.trim(),keyboardHeight:0});},
    keyboardChange:function(e){this.setData({keyboardHeight:Number(e.detail.height)||0});},
    revVisChange:function(e){if(this.data.saving)return;this.setData({visibility:Number(e.detail.value)===1?'public':'private'});this.persist();},
    loadActivity:function(w){
      const start=new Date(w+'T00:00:00'),end=new Date(start),labels={course:'课程学习',work:'作业打卡',good:'报喜',reply:'鼓励伙伴',question:'提问',restart:'重新开始',review:'周复盘'};
      end.setDate(end.getDate()+7);
      this.setData({activity:(this.data.state.activity||[]).filter(function(a){const t=new Date(a.at);return t>=start&&t<end;}).slice(-10).map(function(a){return ymd(new Date(a.at))+' · '+(labels[a.kind]||'成长记录');})});
    },
    submit:function(path,payload,key){
      if(this.data.saving)return;
      const that=this,kind=this.data.mode;
      this.setData({saving:true});
      return request(path,{method:'POST',data:payload}).then(function(r){clearDraft(key);that.setData({body:''});that.triggerEvent('done',submissionReward(r,kind,false));}).catch(toast).then(function(){that.setData({saving:false});});
    },
    submitQuestion:function(){if(!this.data.body.trim())return toast('先写下一句话吧');return this.submit('/member/questions',{body:this.data.body.trim(),visibility:this.data.visIndex?'private':'public'},'question:new');},
    submitAnswer:function(){if(!this.data.body.trim())return toast('请写下回应');return this.submit('/member/questions/'+this.data.questionId+'/answers',{body:this.data.body.trim()},'answer:'+this.data.questionId);},
    submitReview:async function(){
      if(this.data.saving)return;
      const text=this.data.reviewText.trim();
      if(!text)return toast('先写下一句话吧');
      const week=this.data.week,visibility=this.data.visibility;
      this.setData({saving:true});
      try{
        if(this.reviewSync)await this.reviewSync.flush();
        const r=await request('/member/reviews',{method:'POST',data:{week:week,answers:[text],visibility:visibility,draft:false}});
        clearDraft('review:'+week);
        this.triggerEvent('done',submissionReward(r,'review',!!(this.data.state.reviews||{})[week]));
      }catch(e){toast(e);}finally{this.setData({saving:false});}
    }
  }
});
