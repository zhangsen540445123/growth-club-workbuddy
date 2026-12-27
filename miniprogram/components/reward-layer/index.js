const {request}=require('../../services/request');
const {toast}=require('../../utils/errorMap');
const badgeArt=require('../../utils/badge-art');
const celebration=require('../../utils/celebration');

Component({behaviors:[require('../../behaviors/appearance')],
  properties:{reward:{type:Object,value:{}},state:{type:Object,value:{}}},
  data:{stage:'',badge:{},nextLabel:'收入我的收藏',badgeIds:[],boxKeys:[],confetti:[],opening:false,celebrationScenes:[],celebrationEffect:'',celebrationTitle:'',celebrationPoints:0},
  observers:{
    stage:function(stage){this.triggerEvent('visibility',{open:stage==='award'||stage==='box'});},
    state:function(state){if(!this.data.badge.key)return;const current=((state||{}).badgeCatalog||[]).find(b=>(b.key||b.badgeKey)===this.data.badge.key);if(current)this.setData({badge:Object.assign({},this.data.badge,badgeArt.view(current))});},
    reward:function(r){this.enqueueReward(r);}
  },
  lifetimes:{detached:function(){this.rewardDetached=true;this.resetRewards();}},
  pageLifetimes:{
    hide:function(){this.rewardHidden=true;this.resetRewards();},
    show:function(){this.rewardHidden=false;}
  },
  methods:{
    noop:function(){},
    enqueueReward:function(r){
      if(!r||!r.nonce||this.rewardDetached)return;
      const seen=this.seenRewards||(this.seenRewards=[]),id=String(r.nonce);
      if(seen.indexOf(id)>=0)return;
      seen.push(id);if(seen.length>64)seen.shift();
      if(this.rewardHidden)return;
      const queue=this.rewardQueue||(this.rewardQueue=[]);
      queue.push(Object.assign({},r,{badges:(r.badges||[]).slice(),boxes:(r.boxes||[]).slice()}));
      this.startNextReward();
    },
    startNextReward:function(){
      if(this.activeReward||this.rewardHidden||this.rewardDetached)return;
      const reward=(this.rewardQueue||[]).shift();
      if(!reward)return;
      this.activeReward=reward;
      this.rewardGeneration=(this.rewardGeneration||0)+1;
      this.setData({badgeIds:reward.badges,boxKeys:reward.boxes,opening:false});
      if(reward.celebrate)this.startCelebration(reward);else this.next();
    },
    startCelebration:function(reward){
      const generation=this.rewardGeneration;
      let effect='',confetti=[];
      try{effect=celebration.nextEffect();confetti=celebration.particles(effect,this.data.themeTokens||{},generation);}catch(e){console.warn('celebration_animation_unavailable');}
      this.setData({stage:'celebrate',celebrationScenes:[{id:generation}],celebrationEffect:effect,celebrationTitle:celebration.title(reward),celebrationPoints:reward.fresh===false?0:Math.max(0,Number(reward.points)||0),confetti:confetti});
      this.clearCelebrationTimer();
      this.celebrationTimer=setTimeout(()=>{
        if(!this.rewardDetached&&!this.rewardHidden&&generation===this.rewardGeneration&&this.data.stage==='celebrate')this.next();
      },2000);
    },
    clearCelebrationTimer:function(){clearTimeout(this.celebrationTimer);this.celebrationTimer=null;},
    next:function(){
      this.clearCelebrationTimer();
      const ids=this.data.badgeIds,boxes=this.data.boxKeys;
      if(ids.length){
        const key=ids[0],b=(this.data.state.badgeCatalog||[]).find(b=>(b.key||b.badgeKey)===key)||{};
        this.setData({stage:'award',badgeIds:ids.slice(1),nextLabel:ids.length>1?'下一枚徽章':boxes.length?'还有一份惊喜':'收入我的收藏',badge:Object.assign(badgeArt.view(b),{description:b.description||b.requirement||'',hidden:!!b.hidden}),confetti:[],celebrationScenes:[]});
      }else if(boxes.length)this.setData({stage:'box',confetti:[],celebrationScenes:[]});
      else this.close();
    },
    imageError:function(){const b=this.data.badge;if(b.art!==b.fallbackArt)this.setData({'badge.art':b.fallbackArt});},
    close:function(){
      this.clearCelebrationTimer();this.rewardGeneration=(this.rewardGeneration||0)+1;this.activeReward=null;
      this.setData({stage:'',badgeIds:[],boxKeys:[],confetti:[],celebrationScenes:[],opening:false});
      this.triggerEvent('close');this.startNextReward();
    },
    resetRewards:function(){
      this.clearCelebrationTimer();this.rewardGeneration=(this.rewardGeneration||0)+1;this.rewardQueue=[];this.activeReward=null;
      if(!this.rewardDetached)this.setData({stage:'',badgeIds:[],boxKeys:[],confetti:[],celebrationScenes:[],opening:false});
    },
    openBox:function(){
      if(this.data.opening)return;
      const key=this.data.boxKeys[0],generation=this.rewardGeneration;
      if(!key)return this.next();
      const current=()=>!this.rewardHidden&&!this.rewardDetached&&generation===this.rewardGeneration;
      this.setData({opening:true});
      return request('/member/boxes/open',{method:'POST',data:{badgeKey:key}}).then(()=>{
        if(!current())return;
        this.setData({boxKeys:this.data.boxKeys.slice(1),badgeIds:[key]});this.triggerEvent('refresh');this.next();
      }).catch(e=>{if(current())toast(e);}).then(()=>{if(current())this.setData({opening:false});});
    }
  }
});
