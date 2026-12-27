const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const root=path.resolve(__dirname,'../../miniprogram');
const celebration=require(path.join(root,'utils/celebration'));
const plain=value=>JSON.parse(JSON.stringify(value));

function clock(){
  let now=0,id=0;const timers=new Map();
  return {
    timers,setTimeout(fn,delay){timers.set(++id,{fn,at:now+delay});return id;},clearTimeout(key){timers.delete(key);},
    tick(ms){const until=now+ms;while(true){const next=[...timers].filter(([,t])=>t.at<=until).sort((a,b)=>a[1].at-b[1].at)[0];if(!next)break;now=next[1].at;timers.delete(next[0]);next[1].fn();}now=until;}
  };
}
function deferred(){let resolve,reject;const promise=new Promise((yes,no)=>{resolve=yes;reject=no;});return {promise,resolve,reject};}
function harness(file,options={}){
  let spec;const calls=[],events=[],messages=[],warnings=[],drafts=options.drafts||{},timer=clock();
  const request=async(url,settings)=>{calls.push({url,...settings});return options.request?options.request(url,settings):{ok:true,points:3,fresh:true};};
  const app=options.app||{};
  vm.runInNewContext(fs.readFileSync(path.join(root,file),'utf8'),{
    Component:value=>spec=value,Behavior:value=>spec=value,Page:value=>spec=value,module:{exports:{}},
    getApp:()=>app,wx:{showModal(){},showToast(){}},setTimeout:timer.setTimeout,clearTimeout:timer.clearTimeout,
    console:{warn:value=>warnings.push(value)},
    require:name=>{
      if(name.endsWith('/celebration'))return options.celebration||celebration;
      if(name.endsWith('/request'))return {request,getToken:()=>''};
      if(name.endsWith('/errorMap'))return {toast:value=>messages.push(value)};
      if(name.endsWith('/identityStore'))return {readDrafts:()=>drafts,writeDraft:(key,value)=>{drafts[key]=value;},clearDraft:key=>{delete drafts[key];}};
      if(name.endsWith('/ui-model'))return require(path.join(root,'utils/ui-model'));
      if(name.endsWith('/badge-art'))return require(path.join(root,'utils/badge-art'));
      if(name.endsWith('/date'))return {monday:()=>'2026-12-21',ymd:()=>''};
      return {};
    }
  });
  const data={...plain(spec.data||{}),state:{config:{},reviews:{},badgeCatalog:[{key:'a',name:'First',icon:'clip'},{key:'b',name:'Second',icon:'book'},{key:'box',name:'Box',icon:'star'}]},...options.data};
  const instance={...spec.methods,data,triggerEvent:(name,detail)=>events.push({name,detail:detail&&plain(detail)}),setData(patch){
    for(const [key,value]of Object.entries(patch)){const keys=key.split('.');let object=this.data;for(const part of keys.slice(0,-1))object=object[part];object[keys.at(-1)]=value;}
    if(Object.hasOwn(patch,'stage')&&spec.observers&&spec.observers.stage)spec.observers.stage.call(this,patch.stage);
  }};
  return {spec,instance,calls,events,messages,warnings,drafts,timer};
}
function composed(options={}){
  const h=harness('components/member-overlays/index.js',options);
  h.instance.data.courses=[{id:7,title:'Course'}];h.instance.data.courseIndex=0;
  h.instance.data.screen=options.kind||'post';h.instance.data.body='My growth';h.instance.data.tagOptions=['Note'];
  h.instance.editPost=options.post||{};h.instance.draftKey='compose';h.drafts.compose={body:'My growth'};
  return h;
}
function reward(nonce,extra={}){return {nonce,celebrate:true,celebrationKind:'post',badges:[],boxes:[],...extra};}

test('all five submission kinds preserve rewards and carry distinct event IDs even without points',()=>{
  const original={points:0,fresh:false,badges:['a'],boxes:['box']},ids=new Set();
  for(const kind of ['assignment','review','question','post','goodnews']){
    const result=celebration.submissionReward(original,kind,false);
    assert.equal(result.celebrate,true);assert.equal(result.celebrationKind,kind);assert.equal(result.points,0);assert.equal(result.fresh,false);
    assert.deepEqual(result.badges,['a']);assert.deepEqual(result.boxes,['box']);ids.add(result.eventId);
    assert.notEqual(celebration.title(result),'');
  }
  assert.equal(ids.size,5);assert.equal(original.celebrate,undefined);
  for(const kind of ['answer','comment','profile','archive','course','like','official'])assert.equal(celebration.submissionReward(original,kind,false),original);
  assert.equal(celebration.title(celebration.submissionReward({},'assignment',true)),'修改已保存');
});

test('shuffled cycles include every effect exactly once and never repeat across cycle boundaries',()=>{
  const module={exports:{}};vm.runInNewContext(fs.readFileSync(path.join(root,'utils/celebration.js'),'utf8'),{module});
  const effects=Array.from({length:80},()=>module.exports.nextEffect());
  for(let i=0;i<effects.length;i+=4)assert.equal(new Set(effects.slice(i,i+4)).size,4);
  for(let i=1;i<effects.length;i++)assert.notEqual(effects[i],effects[i-1]);
});

test('particles are bounded, expire within two seconds and use each theme palette',()=>{
  const presets=require(path.join(root,'utils/appearance-contract')).presets;
  for(const preset of Object.values(presets))for(const effect of ['rain','cannons','stars','fireworks']){
    const items=celebration.particles(effect,preset.tokens,4),colors=[preset.tokens.brand,preset.tokens.bar,preset.tokens.sky,preset.tokens.unread];
    assert.ok(items.length>0&&items.length<=64);assert.equal(new Set(items.map(p=>p.id)).size,items.length);
    for(const item of items){assert.doesNotMatch(item.style,/NaN|undefined|Infinity/);assert.ok(colors.some(color=>item.style.includes('--c:'+color)));const delay=Number(item.style.match(/animation-delay:(\d+)/)[1]),duration=Number(item.style.match(/animation-duration:(\d+)/)[1]);assert.ok(delay+duration<=2000);}
  }
});

test('new composition and edits of all supported post kinds celebrate after the API succeeds',async()=>{
  for(const kind of ['post','assignment','goodnews']){
    const h=composed({kind,request:()=>({points:0,fresh:false})});await h.instance.submitCompose();
    const done=h.events.find(e=>e.name==='done').detail;assert.equal(done.celebrationKind,kind);assert.equal(done.celebrate,true);assert.equal(done.celebrationEdited,false);assert.equal(done.fresh,false);assert.equal(h.messages.length,0);assert.equal(h.drafts.compose,undefined);
  }
  for(const kind of ['post','assignment','goodnews','review']){
    const h=composed({kind:'edit',post:{id:8,kind}});await h.instance.submitCompose();
    assert.equal(h.calls[0].data.id,8);assert.equal(h.events.find(e=>e.name==='done').detail.celebrationKind,kind);assert.equal(h.events.find(e=>e.name==='done').detail.celebrationEdited,true);
  }
  const h=composed({kind:'assignment',post:{id:9,kind:'assignment'}});await h.instance.submitCompose();assert.equal(h.events.find(e=>e.name==='done').detail.celebrationEdited,true);
});

test('invalid, failed and cancelled compositions do not celebrate or discard input',async()=>{
  for(const uploadFailure of [false,true]){
    const h=composed({request:()=>Promise.reject(Error('API failed'))});
    if(uploadFailure)h.instance.selectComponent=()=>({uploadPending:()=>Promise.reject(Error('Upload failed'))});
    await h.instance.submitCompose();assert.equal(h.events.length,0);assert.equal(h.instance.data.body,'My growth');assert.ok(h.drafts.compose);assert.equal(h.instance.data.saving,false);assert.equal(h.messages.length,1);
  }
  const empty=composed();empty.instance.data.body=' ';await empty.instance.submitCompose();assert.equal(empty.calls.length,0);assert.equal(empty.events.length,0);
  const cancelled=composed();cancelled.instance.close();assert.equal(cancelled.calls.length,0);assert.ok(!cancelled.events.some(e=>e.name==='done'));
});

test('an in-flight composition can be submitted only once',async()=>{
  const pending=deferred(),h=composed({request:()=>pending.promise}),first=h.instance.submitCompose();
  await Promise.resolve();await Promise.resolve();h.instance.submitCompose();assert.equal(h.calls.length,1);
  pending.resolve({});await first;assert.equal(h.events.filter(e=>e.name==='done').length,1);
});

test('questions celebrate, ordinary answers retain their existing feedback',async()=>{
  for(const mode of ['question','answer']){
    const h=harness('components/feedback-sheet/index.js',{data:{mode,body:'My question',questionId:7}});
    await h.instance[mode==='question'?'submitQuestion':'submitAnswer']();const result=h.events.find(e=>e.name==='done').detail;
    assert.equal(!!result.celebrate,mode==='question');assert.equal(h.calls.length,1);
  }
  const h=harness('components/feedback-sheet/index.js',{data:{mode:'question',body:'Keep me'},request:()=>Promise.reject(Error('Failed'))});
  await h.instance.submitQuestion();assert.equal(h.events.length,0);assert.equal(h.instance.data.body,'Keep me');assert.equal(h.instance.data.saving,false);
});

test('manual weekly reviews celebrate on first save and resubmit, autosaved drafts do not',async()=>{
  for(const edited of [false,true]){
    const h=harness('components/feedback-sheet/index.js',{data:{mode:'review',week:'2026-12-21',reviewText:'Reflection'}});
    if(edited)h.instance.data.state.reviews['2026-12-21']={answers:['Old']};
    const scheduled=[];h.instance.reviewSync={schedule:p=>scheduled.push(p),flush:async()=>{}};
    h.instance.persist();assert.equal(h.events.length,0);assert.equal(scheduled.length,1);
    await h.instance.submitReview();const result=h.events.find(e=>e.name==='done').detail;
    assert.equal(result.celebrationKind,'review');assert.equal(result.celebrationEdited,edited);assert.equal(h.calls[0].data.draft,false);
  }
  const h=harness('components/feedback-sheet/index.js',{data:{week:'2026-12-21',reviewText:'Keep reflection'},request:()=>Promise.reject(Error('Failed'))});
  await h.instance.submitReview();assert.equal(h.events.length,0);assert.equal(h.instance.data.reviewText,'Keep reflection');assert.equal(h.instance.data.saving,false);
});

test('member feedback preserves event identity and displays points only once',()=>{
  const h=harness('behaviors/member-ui.js'),r=celebration.submissionReward({points:5},'post',false);
  h.instance.showReward(r);assert.equal(h.instance.data.rewardInfo.nonce,r.eventId);assert.equal(h.messages.length,0);
  h.instance.showReward({...r,fresh:false});assert.equal(h.instance.data.rewardInfo.points,0);assert.equal(h.instance.data.rewardInfo.nonce,r.eventId);
  h.instance.showReward({points:3});const first=h.instance.data.rewardInfo.nonce;h.instance.showReward({points:3});assert.notEqual(h.instance.data.rewardInfo.nonce,first);assert.equal(h.messages.length,2);
});

test('refresh failure after a successful submission has a distinct message, including course detail',async()=>{
  const h=harness('behaviors/member-ui.js',{app:{invalidateRefresh(){},refreshState:()=>Promise.reject(Error('Network failed'))}});
  await h.instance.uiDone({detail:celebration.submissionReward({},'post',false)});
  assert.equal(h.instance.data.rewardInfo.celebrate,true);assert.match(h.messages[0],/已提交成功.*刷新失败/);
  const detail=harness('pages/course-detail/course-detail.js');let context;
  detail.instance.showReward=r=>{detail.reward=r;};detail.instance.refresh=options=>{context=options;};
  detail.spec.uiDone.call(detail.instance,{detail:{celebrate:true}});assert.equal(detail.reward.celebrate,true);assert.equal(context.afterSubmission,true);assert.equal(detail.instance.data.workFilter,'我的作业');
});

test('rewards queue in celebration, multiple badges, box, next celebration order',async()=>{
  const h=harness('components/reward-layer/index.js'),i=h.instance;
  i.enqueueReward(reward('first',{badges:['a','b'],boxes:['box'],points:3}));i.enqueueReward(reward('second'));
  assert.equal(i.data.stage,'celebrate');assert.equal(i.data.celebrationPoints,3);assert.equal(h.timer.timers.size,1);
  assert.ok(!h.events.some(e=>e.name==='visibility'&&e.detail.open));
  h.timer.tick(1999);assert.equal(i.data.stage,'celebrate');h.timer.tick(1);assert.equal(i.data.stage,'award');assert.equal(i.data.badge.key,'a');
  i.next();assert.equal(i.data.badge.key,'b');i.next();assert.equal(i.data.stage,'box');
  await i.openBox();assert.equal(i.data.stage,'award');assert.equal(i.data.badge.key,'box');assert.equal(h.calls.length,1);
  i.next();assert.equal(i.data.stage,'celebrate');assert.equal(i.activeReward.nonce,'second');h.timer.tick(2000);
  assert.equal(i.data.stage,'');assert.equal(h.timer.timers.size,0);assert.equal(i.rewardQueue.length,0);assert.equal(i.data.confetti.length,0);
});

test('duplicate events do not restart animations and ordinary events do not close pending badges',()=>{
  const h=harness('components/reward-layer/index.js'),i=h.instance,r=reward('same',{badges:['a'],fresh:false,points:5});
  i.enqueueReward(r);const generation=i.rewardGeneration;h.timer.tick(1000);i.enqueueReward(r);assert.equal(i.rewardGeneration,generation);assert.equal(i.data.celebrationPoints,0);
  h.timer.tick(1000);assert.equal(i.data.stage,'award');i.enqueueReward({nonce:'like'});assert.equal(i.data.stage,'award');i.next();assert.equal(i.data.stage,'');assert.equal(h.timer.timers.size,0);
});

test('twenty consecutive celebrations leave no nodes, timers or queued rewards',()=>{
  const h=harness('components/reward-layer/index.js'),i=h.instance;
  for(let n=0;n<20;n++){i.enqueueReward(reward('repeat-'+n));assert.equal(i.data.stage,'celebrate');assert.ok(i.data.confetti.length<=64);h.timer.tick(2000);assert.equal(i.data.stage,'');assert.equal(i.data.confetti.length,0);assert.equal(i.data.celebrationScenes.length,0);assert.equal(h.timer.timers.size,0);assert.equal(i.rewardQueue.length,0);}
});

test('page hiding and detaching clear pending work; a stale timer cannot end a new effect',()=>{
  const h=harness('components/reward-layer/index.js'),i=h.instance;
  i.enqueueReward(reward('old'));const stale=[...h.timer.timers.values()][0].fn;
  h.spec.pageLifetimes.hide.call(i);assert.equal(i.data.stage,'');assert.equal(h.timer.timers.size,0);
  i.enqueueReward(reward('hidden'));h.spec.pageLifetimes.show.call(i);i.enqueueReward(reward('hidden'));assert.equal(i.data.stage,'');
  i.enqueueReward(reward('new'));stale();assert.equal(i.data.stage,'celebrate');assert.equal(i.activeReward.nonce,'new');
  h.spec.lifetimes.detached.call(i);assert.equal(h.timer.timers.size,0);assert.equal(i.activeReward,null);assert.equal(i.rewardQueue.length,0);
});

test('a box response arriving after page hiding cannot overwrite a newer reward',async()=>{
  const pending=deferred(),h=harness('components/reward-layer/index.js',{request:()=>pending.promise}),i=h.instance;
  i.enqueueReward({nonce:'box',boxes:['box']});const opening=i.openBox();assert.equal(i.data.opening,true);
  h.spec.pageLifetimes.hide.call(i);h.spec.pageLifetimes.show.call(i);i.enqueueReward(reward('new'));pending.resolve({});await opening;
  assert.equal(i.data.stage,'celebrate');assert.equal(i.activeReward.nonce,'new');assert.ok(!h.events.some(e=>e.name==='refresh'));
});

test('failed box opening remains retryable and an animation failure still advances to awards',async()=>{
  let attempts=0;const h=harness('components/reward-layer/index.js',{request:()=>++attempts===1?Promise.reject(Error('Failed')):{}}),i=h.instance;
  i.enqueueReward({nonce:'box',boxes:['box']});await i.openBox();assert.equal(i.data.stage,'box');assert.equal(i.data.opening,false);await i.openBox();assert.equal(i.data.stage,'award');assert.equal(i.data.badge.key,'box');
  const broken=harness('components/reward-layer/index.js',{celebration:{...celebration,particles(){throw Error('Animation unavailable');}}});
  broken.instance.enqueueReward(reward('fallback',{badges:['a']}));assert.equal(broken.instance.data.stage,'celebrate');assert.equal(broken.instance.data.confetti.length,0);assert.equal(broken.warnings.length,1);broken.timer.tick(2000);assert.equal(broken.instance.data.stage,'award');
});
