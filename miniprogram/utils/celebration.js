const EFFECTS=['rain','cannons','stars','fireworks'];
const TITLES={assignment:'作业提交成功',review:'周复盘已保存',question:'问题提交成功',post:'动态发布成功',goodnews:'为自己庆祝'};
let sequence=0,bag=[],lastEffect='';

function nextEventId(){return 'reward-'+Date.now()+'-'+(++sequence);}
function submissionReward(reward,kind,edited){
  if(!Object.prototype.hasOwnProperty.call(TITLES,kind))return reward;
  return Object.assign({},reward,{celebrate:true,celebrationKind:kind,celebrationEdited:!!edited,eventId:nextEventId()});
}
function title(reward){return reward.celebrationEdited?'修改已保存':TITLES[reward.celebrationKind]||TITLES.goodnews;}
function nextEffect(){
  if(!bag.length){
    bag=EFFECTS.slice();
    for(let i=bag.length-1;i>0;i--){const j=Math.floor(Math.random()*(i+1));[bag[i],bag[j]]=[bag[j],bag[i]];}
    if(bag[0]===lastEffect)[bag[0],bag[1]]=[bag[1],bag[0]];
  }
  lastEffect=bag.shift();
  return lastEffect;
}
function particles(effect,tokens,generation){
  const colors=[tokens.brand||'#3b5436',tokens.bar||'#78966d',tokens.sky||'#4285f4',tokens.unread||'#e35b4a'];
  const count=effect==='fireworks'?54:effect==='stars'?40:48;
  return Array.from({length:count},function(_,i){
    const angle=i*2.399,spread=12+(i%9)*3;
    let left,top,x,y,mx,my,delay=i%6*28,duration=1750,shape='paper',size=6+i%4;
    if(effect==='rain'){
      left=2+(i*37)%96;top=-4-(i%5)*3;x=(i%7-3)*3;y=90+(i%4)*7;mx=x/2;my=y/2;
    }else if(effect==='cannons'){
      const side=i%2?1:-1;
      left=side===1?102:-2;top=74;x=-side*(25+i%12*3);y=-18-i%8*3;mx=x*.65;my=-40-i%9*4;
    }else if(effect==='stars'){
      left=50;top=42;x=Math.cos(angle)*spread;y=Math.sin(angle)*spread*.7;mx=x*.7;my=y*.7;shape='star';size=10+i%5*2;
    }else{
      const group=i%3,a=Math.floor(i/3)*Math.PI*2/18;
      left=[25,73,50][group];top=[27,23,40][group];x=Math.cos(a)*spread*.7;y=Math.sin(a)*spread*.48;mx=x*.8;my=y*.8;delay=group*190;duration=1450;shape='spark';size=4+i%3;
    }
    return {id:generation+'-'+i,shape:shape,style:'left:'+left+'vw;top:'+top+'vh;--x:'+x.toFixed(2)+'vw;--y:'+y.toFixed(2)+'vh;--mx:'+mx.toFixed(2)+'vw;--my:'+my.toFixed(2)+'vh;--r:'+(i*71)+'deg;--c:'+colors[i%colors.length]+';--size:'+size+'px;animation-delay:'+delay+'ms;animation-duration:'+duration+'ms'};
  });
}
module.exports={nextEventId,submissionReward,title,nextEffect,particles};
