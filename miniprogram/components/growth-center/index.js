const {request}=require('../../services/request');
const {toast}=require('../../utils/errorMap');
const LABELS={course:'完成课程',work:'提交作业',good:'分享报喜',reply:'鼓励伙伴',review:'完成周复盘',question:'提出困惑',restart:'温柔重启',letter:'写下五年后的信',goals:'年度目标九宫格',vision:'愿景图'};
Component({
  properties:{show:{type:Boolean,value:false},state:{type:Object,value:{}}},
  data:{score:0,badges:[],boxes:[],ledger:[]},
  observers:{'show,state':function(show,state){if(!show)return;const s=state||{};const game=s.game||{};const cat=s.badgeCatalog||[];const got=game.badges||[];this.setData({score:(game.ledger||[]).reduce(function(n,x){return n+(Number(x.points)||0);},0),boxes:(game.boxes||[]).map(function(k){return {key:k};}),badges:cat.filter(function(b){return !b.hidden||got.indexOf(b.key)>=0;}).map(function(b){return {key:b.key,name:b.name,icon:b.icon==='clip'?'📎':b.icon==='mail'?'✉':b.icon==='grid'?'▦':b.icon==='book'?'📖':b.icon==='pen'?'✎':b.icon==='heart'?'♡':b.icon==='home'?'⌂':'✦',hidden:!!b.hidden,unlocked:got.indexOf(b.key)>=0};}),ledger:(game.ledger||[]).slice().reverse().slice(0,20).map(function(x){return {key:x.key,label:LABELS[x.kind]||'成长记录',points:x.points};})});}},
  methods:{noop:function(){},close:function(){this.triggerEvent('close');},openBox:function(e){const that=this;request('/member/boxes/open',{method:'POST',data:{badgeKey:e.currentTarget.dataset.key}}).then(function(r){that.triggerEvent('opened',r);that.triggerEvent('close');}).catch(toast);}}
});