const contents=require('../../services/public-content');
Component({
  behaviors:[require('../../behaviors/appearance')],
  properties:{mode:{type:String,value:'all',observer:function(){if(this.active)this.reload();}}},
  data:{query:'',sections:[],items:[],page:1,hasMore:false,loading:false,error:'',total:0},
  lifetimes:{attached:function(){this.active=true;this.reload();},detached:function(){this.active=false;this.sequence=(this.sequence||0)+1;}},
  pageLifetimes:{show:function(){this.active=true;this.reload();},hide:function(){this.active=false;this.sequence=(this.sequence||0)+1;this.setData({items:[],sections:[],loading:false});}},
  methods:{
    reload:function(){return this.load(1);},
    load:async function(page){
      const turn=this.sequence=(this.sequence||0)+1,mode=this.data.mode;
      this.setData({loading:true,error:'',...(page===1?{items:[],sections:[],hasMore:false}:{} )});
      try{
        if(mode==='home'){
          const results=await Promise.all([contents.list({type:'course',size:3}),contents.list({type:'qa',size:3})]);
          if(!this.active||turn!==this.sequence)return;
          this.setData({sections:[{type:'course',title:'公开课程推荐',items:results[0].items},{type:'qa',title:'公开答疑精选',items:results[1].items}]});
        }else{
          const r=await contents.list({...(mode==='course'||mode==='qa'?{type:mode}:{}),q:this.data.query,page:page,size:20});
          if(!this.active||turn!==this.sequence)return;
          this.setData({items:page===1?r.items:this.data.items.concat(r.items),page:r.page,hasMore:r.hasMore,total:r.total});
        }
      }catch(e){if(this.active&&turn===this.sequence)this.setData({error:e.message});}
      finally{if(this.active&&turn===this.sequence)this.setData({loading:false});}
    },
    queryInput:function(e){this.setData({query:e.detail.value});},
    search:function(){return this.load(1);},
    more:function(){if(!this.data.loading&&this.data.hasMore)return this.load(this.data.page+1);},
    open:function(e){const d=e.currentTarget.dataset;wx.navigateTo({url:'/pages/public-detail/public-detail?'+(d.courseId?'courseId='+d.courseId:'id='+d.id)});},
    openList:function(e){wx.navigateTo({url:'/pages/public-list/public-list?type='+e.currentTarget.dataset.type});},
    imageError:function(e){const id=Number(e.currentTarget.dataset.id);this.setData({items:this.data.items.map(i=>Number(i.id)===id?Object.assign({},i,{coverUrl:''}):i),sections:this.data.sections.map(s=>Object.assign({},s,{items:s.items.map(i=>Number(i.id)===id?Object.assign({},i,{coverUrl:''}):i)}))});}
  }
});
