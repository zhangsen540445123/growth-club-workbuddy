const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const path=require('node:path');
function form(options={}){
  let def,token='alice';const calls=[],events=[],drafts=options.drafts||{};
  const round={id:12,canSubmit:true,myVersion:0,title:'测试期'};
  vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../../miniprogram/components/qa-question/index.js'),'utf8'),{
    Component:d=>def=d,require:n=>{
      if(n.endsWith('/request'))return {getToken:()=>token,request:async(url,args)=>{calls.push({url,args});if(options.request)return options.request(url,args);if(url.endsWith('/current'))return {round};return {id:1,points:0,fresh:false};}};
      if(n.endsWith('/identityStore'))return {readDrafts:()=>drafts,writeDraft:(k,v)=>drafts[k]=structuredClone(v),clearDraft:k=>delete drafts[k]};
      if(n.endsWith('/celebration'))return {submissionReward:(r,kind,editing)=>({...r,kind,editing,celebrate:true})};return {};
    }});
  const sheet={data:{...structuredClone(def.data),show:true,questionId:0,roundId:0},...def.methods,setData(p){for(const[k,v]of Object.entries(p)){const parts=k.split('.');if(parts.length===2)this.data[parts[0]][parts[1]]=v;else this.data[k]=v;}},triggerEvent:(...e)=>events.push(e)};
  return {sheet,calls,events,drafts,switchUser:()=>{token='bob';},def};
}
test('SPAH requires fields, private by default and zero points still celebrates',async()=>{
  const {sheet,calls,events}=form();await sheet.load();assert.equal(sheet.data.form.visibility,'private');
  await sheet.submit();assert.equal(calls.length,1);assert.match(sheet.data.error,/背景/);
  Object.assign(sheet.data.form,{situation:'背景',problem:'困惑',helpText:'期待'});await sheet.submit();
  assert.equal(calls.length,2);assert.equal(calls[1].args.data.roundId,12);assert.equal(events[0][0],'done');assert.equal(events[0][1].celebrate,true);
});
test('failed request keeps draft and does not celebrate',async()=>{
  const f=form({request:async(url)=>{if(url.endsWith('/current'))return {round:{id:12,canSubmit:true,myVersion:0}};throw new Error('名额已满');}});
  await f.sheet.load();Object.assign(f.sheet.data.form,{situation:'背景',problem:'问题',helpText:'期待'});await f.sheet.submit();
  assert.equal(f.events.length,0);assert.equal(f.drafts['qa:12'].problem,'问题');assert.equal(f.sheet.data.saving,false);assert.match(f.sheet.data.error,/名额已满/);
});
test('stale draft cannot silently overwrite server revision',async()=>{
  const f=form({drafts:{'qa:12':{version:8,situation:'旧背景',problem:'旧问题',helpText:'期待'}}});await f.sheet.load();
  assert.equal(f.sheet.data.conflict,true);await f.sheet.submit();assert.equal(f.calls.length,1);
  f.sheet.keepDraft();assert.equal(f.sheet.data.form.version,0);assert.equal(f.sheet.data.form.problem,'旧问题');
});
test('identity change during request cannot clear another account draft or emit reward',async()=>{
  let release;const f=form({request:async(url)=>url.endsWith('/current')?{round:{id:12,canSubmit:true,myVersion:0}}:new Promise(r=>release=r)});
  await f.sheet.load();Object.assign(f.sheet.data.form,{situation:'背景',problem:'问题',helpText:'期待'});const pending=f.sheet.submit();
  f.switchUser();release({id:1});await pending;assert.equal(f.events.length,0);assert.equal(f.drafts['qa:12'].problem,'问题');
});
test('hidden form ignores delayed period request',async()=>{
  let release;const f=form({request:()=>new Promise(r=>release=r)});const pending=f.sheet.load();f.def.observers.show.call(f.sheet,false);release({round:{id:12,canSubmit:true}});await pending;assert.equal(f.sheet.data.round,null);
});
test('server conflict reloads the latest revision and keeps the local draft',async()=>{
  let revised=false;
  const f=form({request:async(url,args)=>{
    if(args?.method==='POST'){revised=true;throw Object.assign(new Error('已修改'),{status:409});}
    if(url.endsWith('/current'))return {round:{id:12,canSubmit:true,canEdit:true,myVersion:revised?2:0,myQuestionId:revised?3:0}};
    return {id:3,version:2,problem:'服务器版本',situation:'背景',helpText:'期待',visibility:'private'};
  }});
  await f.sheet.load();Object.assign(f.sheet.data.form,{situation:'背景',problem:'本地版本',helpText:'期待'});await f.sheet.submit();
  assert.equal(f.sheet.data.conflict,true);assert.equal(f.sheet.data.form.problem,'本地版本');
  f.sheet.keepDraft();assert.equal(f.sheet.data.form.version,2);assert.equal(f.events.length,0);
});
function pageHarness(file,request){
  let def;const wx={createVideoContext:()=>({pause(){}}),navigateTo(){},stopPullDownRefresh(){}};
  vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../../miniprogram/pages/'+file),'utf8'),{
    Page:d=>def=d,wx,console,setTimeout,clearTimeout,getApp:()=>({globalData:{}}),
    require:n=>n.endsWith('/request')?{request,getToken:()=> 'alice'}:n.endsWith('/qa')?require('../../miniprogram/utils/qa'):{}
  });
  return {...def,_wx:wx,data:structuredClone(def.data),pageActive:true,setData(p){Object.assign(this.data,p);}};
}
test('switching tabs while a request is pending loads the new tab and ignores the old result',async()=>{
  let release;const p=pageHarness('qa/qa.js',async(url,args)=>{
    if(url.endsWith('/current'))return {round:{id:12}};
    if(args.data.mine)return {items:[{id:2}],hasMore:false};
    return new Promise(r=>release=r);
  });
  const old=p.loadQa();await new Promise(r=>setImmediate(r));p.data.tab='我的答疑';await p.loadQa();
  release({items:[{id:1}],hasMore:false});await old;
  assert.equal(p.data.items[0].id,2);assert.equal(p.data.qaLoading,false);
});
test('playing a replay suppresses state refresh and hiding the page clears playback state',()=>{
  const p=pageHarness('qa-detail/qa-detail.js',async()=>({}));let calls=0;p.loadDetail=()=>calls++;
  p.data.videoUrl='/api/media/stream/fixture';p.data.videoShow=true;p.applyState();assert.equal(calls,0);
  p.onHide();assert.equal(p.data.videoUrl,'');assert.equal(p.data.videoShow,false);assert.equal(p.pageActive,false);
});
test('withdrawal confirmation survives background refresh but ignores navigation away',async()=>{
  const calls=[];const p=pageHarness('qa-detail/qa-detail.js',async(url,args)=>{calls.push({url,args});return {};});
  p.data.kind='question';p.data.id=42;p.data.item={id:42,version:3};p.turn=1;
  let confirm;p._wx.showModal=options=>confirm=options.success;p.loadDetail=async()=>{};
  p.withdraw();p.turn++;await confirm({confirm:true});
  assert.equal(calls.length,1);assert.equal(calls[0].args.data.version,3);
  p.withdraw();p.pageActive=false;await confirm({confirm:true});assert.equal(calls.length,1);
});

const qaModel=require('../../miniprogram/utils/qa');
const baseRound={id:12,title:'本期答疑',used:6,capacity:10,phase:'open',canSubmit:true,materials:[],serverTime:'2026-12-29T10:00:00+08:00'};
test('QA hero preserves server permissions and distinguishes withdrawn from submitted',()=>{
  const open=qaModel.round(baseRound);assert.equal(open.hero.action,'submit');assert.equal(open.progress,60);
  const denied=qaModel.round({...baseRound,canSubmit:false});assert.equal(denied.hero.action,'round');
  const mine=qaModel.round({...baseRound,submitted:true,myQuestionId:3,canSubmit:false});assert.equal(mine.hero.action,'mine');assert.equal(mine.hero.badge,'已提交');
  const withdrawn=qaModel.round({...baseRound,submitted:false,myQuestionId:3});assert.equal(withdrawn.hero.action,'submit');assert.equal(withdrawn.hero.badge,'开放中');
  assert.equal(qaModel.round({...baseRound,phase:'full',canSubmit:false}).hero.badge,'名额已满');
  assert.equal(qaModel.round({...baseRound,phase:'full',canSubmit:false,submitted:true}).hero.action,'mine');
  assert.equal(qaModel.round({...baseRound,materials:[{kind:'replay'}]}).hero.action,'submit');
});
test('live and published phases remain primary while the personal status stays independent',()=>{
  const upcoming=qaModel.round({...baseRound,submitted:true,phase:'upcoming',liveStartsAt:'2026-12-29T20:00:00',meetingNumber:'123'});
  assert.equal(upcoming.submitted,true);assert.equal(upcoming.hero.action,'meeting');assert.equal(upcoming.hero.title,'今晚，我们聊聊。');
  assert.match(qaModel.round({...baseRound,phase:'upcoming',liveStartsAt:'2026-12-30T20:00:00'}).hero.title,/下一次/);
  assert.equal(qaModel.round({...baseRound,phase:'live',liveStartsAt:'2026-12-29T10:00:00'}).hero.action,'round');
  const published=qaModel.round({...baseRound,submitted:true,phase:'published',materials:[{kind:'transcript'}]});
  assert.equal(published.hero.button,'回顾本期答疑');assert.equal(published.hero.badge,'逐字稿已更新');assert.equal(published.replayReady,false);
  assert.equal(qaModel.round({...baseRound,phase:'preparing'}).hero.button,'查看整理进展');
});
test('cancelled and archived periods never present a submit or live invitation',()=>{
  for(const phase of ['cancelled','archived']){
    const r=qaModel.round({...baseRound,phase,materials:[{kind:'replay'}],submitted:true});
    assert.equal(r.hero.action,'round');assert.equal(r.hero.button,'查看本期记录');
  }
  assert.equal(qaModel.round({...baseRound,phase:'scheduled'}).hero.badge,'尚未开放');
  assert.equal(qaModel.round({...baseRound,phase:'closed'}).hero.badge,'提问已截止');
  assert.equal(qaModel.round(null),null);
});
test('own question summary is optional and a late response cannot repopulate a hidden page',async()=>{
  let release;const calls=[];
  const p=pageHarness('qa/qa.js',async(url)=>{calls.push(url);return new Promise(r=>release=r);});
  p.generation=1;p.qaToken='alice';
  await p.loadOwnSummary({...baseRound,submitted:false,myQuestionId:3},1);assert.equal(calls.length,0);
  const pending=p.loadOwnSummary({...baseRound,submitted:true,myQuestionId:3},1);
  p.onHide();release({problem:'仅本人可见'});await pending;assert.equal(p.data.myQuestionSummary,'');
  p.pageActive=true;p.generation=3;
  const next=p.loadOwnSummary({...baseRound,submitted:true,myQuestionId:3},3);release({problem:'新的问题'});await next;
  assert.equal(p.data.myQuestionSummary,'新的问题');
});
test('the primary action checks permission and copies meeting information without launching another app',()=>{
  const p=pageHarness('qa/qa.js',async()=>({}));const actions=[];
  p.openQuestion=()=>actions.push('submit');p.openRound=()=>actions.push('round');p.openItem=()=>actions.push('mine');p._wx.setClipboardData=o=>actions.push(o.data);
  p.data.round=qaModel.round(baseRound);p.openQaPrimary();
  p.data.round.canSubmit=false;p.openQaPrimary();
  p.data.round=qaModel.round({...baseRound,submitted:true,myQuestionId:3});p.openQaPrimary();
  p.data.round=qaModel.round({...baseRound,phase:'upcoming',meetingNumber:'123',liveStartsAt:'2026-12-29T20:00:00'});p.openQaPrimary();
  assert.deepEqual(actions.slice(0,3),['submit','round','mine']);assert.match(actions[3],/123/);
});
