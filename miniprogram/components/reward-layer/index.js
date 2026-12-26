const {request}=require('../../services/request');const {toast}=require('../../utils/errorMap');
const badgeArt=require('../../utils/badge-art');
Component({behaviors:[require('../../behaviors/appearance')],
  properties:{reward:{type:Object,value:{}},state:{type:Object,value:{}}},
  data:{stage:'',badge:{},nextLabel:'收入我的收藏',badgeIds:[],boxKeys:[],confetti:[],opening:false},
  observers:{
    stage:function(stage){this.triggerEvent('visibility',{open:stage==='award'||stage==='box'});},
    state:function(state){if(!this.data.badge.key)return;const current=((state||{}).badgeCatalog||[]).find(b=>(b.key||b.badgeKey)===this.data.badge.key);if(current)this.setData({badge:Object.assign({},this.data.badge,badgeArt.view(current))});},
    reward:function(r){if(!r||!r.nonce)return;this.setData({badgeIds:(r.badges||[]).slice(),boxKeys:(r.boxes||[]).slice()});if(r.celebrate){this.setData({stage:'celebrate',confetti:this.pieces(48)});clearTimeout(this.celebrationTimer);this.celebrationTimer=setTimeout(()=>this.next(),2000);}else this.next();}
  },
  lifetimes:{detached:function(){clearTimeout(this.celebrationTimer);}},
  methods:{
    noop:function(){},
    pieces:function(n){const tokens=this.data.themeTokens||{},colors=[tokens.brand||'#e88943',tokens.bar||'#78966d','#e8c382','#d8a5a0'];return Array.from({length:n},function(_,i){const a=i*2.399,r=110+(i%8)*24;return {id:i,style:'--x:'+Math.cos(a)*r+'px;--y:'+Math.sin(a)*r+'px;--r:'+i*71+'deg;--c:'+colors[i%4]};});},
    next:function(){const ids=this.data.badgeIds,boxes=this.data.boxKeys;if(ids.length){const key=ids[0],b=(this.data.state.badgeCatalog||[]).find(b=>(b.key||b.badgeKey)===key)||{};this.setData({stage:'award',badgeIds:ids.slice(1),nextLabel:ids.length>1?'下一枚徽章':boxes.length?'还有一份惊喜':'收入我的收藏',badge:Object.assign(badgeArt.view(b),{description:b.description||b.requirement||'',hidden:!!b.hidden}),confetti:this.pieces(36)});}else if(boxes.length)this.setData({stage:'box'});else this.close();},
    imageError:function(){const b=this.data.badge;if(b.art!==b.fallbackArt)this.setData({'badge.art':b.fallbackArt});},
    close:function(){clearTimeout(this.celebrationTimer);this.setData({stage:''});this.triggerEvent('close');},
    openBox:function(){if(this.data.opening)return;const key=this.data.boxKeys[0],that=this;if(!key)return this.next();this.setData({opening:true});request('/member/boxes/open',{method:'POST',data:{badgeKey:key}}).then(function(){that.setData({boxKeys:that.data.boxKeys.slice(1),badgeIds:[key]});that.triggerEvent('refresh');that.next();}).catch(toast).then(function(){that.setData({opening:false});});}
  }
});
