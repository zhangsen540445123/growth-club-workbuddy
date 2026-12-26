const {request}=require('../../services/request');
const {toast}=require('../../utils/errorMap');
const badgeArt=require('../../utils/badge-art');
const LABELS={course:'课程学习',work:'作业打卡',question:'成长提问',good:'分享报喜',reply:'同伴鼓励',review:'周复盘',restart:'温柔重启',letter:'五年后的信',goals:'年度目标九宫格',vision:'愿景图'};
Component({behaviors:[require('../../behaviors/appearance')],
  properties:{show:{type:Boolean,value:false},state:{type:Object,value:{}},boxMode:{type:Boolean,value:false}},
  data:{screen:'collection',title:'我的成长收藏',score:0,year:0,badges:[],badgeCount:0,boxes:[],ledger:[],selected:{},opening:false},
  observers:{
    'show,state':function(show,state){
      if(!show)return;
      const s=state||{},game=s.game||{},cat=s.badgeCatalog||[],got=(game.badges||[]).map(b=>typeof b==='string'?b:b.badgeKey||b.badge_key||b.key);
      const badges=cat.filter(b=>!b.hidden||got.indexOf(b.key||b.badgeKey)>=0).map(b=>Object.assign(badgeArt.view(b),{description:b.description||b.requirement||b.conditionText,hidden:!!b.hidden,unlocked:got.indexOf(b.key||b.badgeKey||b.badge_key)>=0}));
      const update={year:(s.config||{}).currentYear||(s.meta||{}).currentYear,score:(game.ledger||[]).reduce((n,x)=>n+(Number(x.points)||0),0),boxes:(game.boxes||[]).map(b=>typeof b==='string'?b:b.badgeKey||b.badge_key||b.key),badgeCount:got.length,badges:badges,ledger:(game.ledger||[]).filter(x=>Number(x.points)!==0).slice().reverse().slice(0,20).map(x=>({key:x.key,label:LABELS[x.kind]||'成长记录',points:x.points,day:String(x.day||'').slice(0,10)}))};
      if(this.data.selected.key){const current=cat.find(b=>(b.key||b.badgeKey)===this.data.selected.key);if(current)update.selected=Object.assign({},this.data.selected,badgeArt.view(current));}
      this.setData(update);
    },
    'show,boxMode':function(show,boxMode){if(show)this.setData({screen:boxMode?'box':'collection',title:boxMode?'一份不期而遇的惊喜':'我的成长收藏'});}
  },
  methods:{
    noop:function(){},close:function(){this.triggerEvent('close');},
    collection:function(){this.setData({screen:'collection',title:'我的成长收藏'});},
    detail:function(e){const badge=e.currentTarget.dataset.badge;this.setData({screen:'detail',selected:badge,title:badge.name});},
    showBox:function(){this.setData({screen:'box',title:'一份不期而遇的惊喜'});},
    imageError:function(e){const key=e.currentTarget.dataset.key,patch={};this.data.badges.forEach((b,i)=>{if(b.key===key&&b.art!==b.fallbackArt)patch['badges['+i+'].art']=b.fallbackArt;});if(this.data.selected.key===key&&this.data.selected.art!==this.data.selected.fallbackArt)patch['selected.art']=this.data.selected.fallbackArt;if(Object.keys(patch).length)this.setData(patch);},
    openBox:function(){
      if(this.data.opening)return;const key=this.data.boxes[0],that=this;if(!key)return this.collection();this.setData({opening:true});
      request('/member/boxes/open',{method:'POST',data:{badgeKey:key}}).then(function(r){const badge=(that.data.state.badgeCatalog||[]).find(b=>(b.key||b.badgeKey)===key)||{};that.setData({screen:'award',title:'这一刻，值得庆祝',selected:Object.assign(badgeArt.view(badge),{description:badge.description||badge.requirement}),boxes:that.data.boxes.slice(1)});that.triggerEvent('opened',r);}).catch(toast).then(function(){that.setData({opening:false});});
    }
  }
});
