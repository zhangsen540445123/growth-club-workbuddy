const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const root=path.join(__dirname,'../../miniprogram');

function navigation({unsupported=false}={}){
  const calls=[],messages=[],module={exports:{}};
  const wx=unsupported?{}:{navigateToMiniProgram:options=>calls.push(options)};
  vm.runInNewContext(fs.readFileSync(path.join(root,'utils/goal-mini-program.js'),'utf8'),{
    module,wx,require:name=>{
      assert.equal(name,'./errorMap');
      return {toast:message=>messages.push(message)};
    }
  });
  return {api:module.exports,wx,calls,messages};
}

function mine(h,bound=true){
  let definition;
  const panels=[];
  vm.runInNewContext(fs.readFileSync(path.join(root,'pages/mine/mine.js'),'utf8'),{
    Page:value=>{definition=value;},
    require:name=>name.endsWith('/goal-mini-program')?h.api:{}
  });
  const page={...definition,data:{...definition.data,bound,state:{goals:['Keep my saved goals']}},openPanel:key=>panels.push(key)};
  const tap=key=>page.openArchive({currentTarget:{dataset:{key}}});
  return {page,panels,tap};
}

test('goals entry synchronously launches the target annual grid instead of the local editor',()=>{
  const h=navigation(),p=mine(h);
  p.tap('goals');
  assert.equal(h.calls.length,1);
  assert.equal(h.calls[0].appId,'wxd3578c75e67172b3');
  assert.equal(h.calls[0].path,'pages/goals/goals');
  assert.equal(h.calls[0].envVersion,'release');
  assert.deepEqual(p.panels,[]);
  assert.deepEqual(p.page.data.state.goals,['Keep my saved goals']);
  assert.equal(h.messages.length,0);
});

test('navigation sends no phone, identity, tokens, or external-account credentials',()=>{
  const h=navigation();h.api.openGoalsMiniProgram();
  assert.deepEqual(Object.keys(h.calls[0]).sort(),['appId','envVersion','fail','path','success']);
});

test('rapid duplicate taps do not stack launches and returning allows opening again',()=>{
  const h=navigation();h.api.openGoalsMiniProgram();h.api.openGoalsMiniProgram();
  assert.equal(h.calls.length,1);
  h.calls[0].success();h.api.openGoalsMiniProgram();
  assert.equal(h.calls.length,2);
});

test('cancelling or declining the native confirmation is silent and remains retryable',()=>{
  for(const reason of ['cancel','user deny']){
    const h=navigation();h.api.openGoalsMiniProgram();
    h.calls[0].fail({errMsg:'navigateToMiniProgram:fail '+reason});
    assert.deepEqual(h.messages,[]);
    h.api.openGoalsMiniProgram();assert.equal(h.calls.length,2);
  }
});

test('launch failures leave the archive intact, show a useful error and allow retry',()=>{
  const h=navigation(),p=mine(h);p.tap('goals');
  h.calls[0].fail({errMsg:'navigateToMiniProgram:fail app not found'});
  assert.deepEqual(h.messages,['暂时无法打开目标小程序，请稍后重试。']);
  assert.deepEqual(p.page.data.state.goals,['Keep my saved goals']);
  assert.deepEqual(p.panels,[]);
  p.tap('goals');assert.equal(h.calls.length,2);
});

test('synchronous SDK exceptions release the duplicate guard and do not escape the handler',()=>{
  const h=navigation();
  h.wx.navigateToMiniProgram=()=>{throw Error('SDK unavailable');};
  assert.doesNotThrow(()=>h.api.openGoalsMiniProgram());
  assert.equal(h.messages.length,1);
  h.wx.navigateToMiniProgram=options=>h.calls.push(options);
  h.api.openGoalsMiniProgram();assert.equal(h.calls.length,1);
});

test('unsupported WeChat versions explain the problem without changing saved content',()=>{
  const h=navigation({unsupported:true}),p=mine(h);
  assert.doesNotThrow(()=>p.tap('goals'));
  assert.equal(h.calls.length,0);
  assert.deepEqual(h.messages,['当前微信版本不支持打开目标小程序，请升级微信后重试。']);
  assert.deepEqual(p.page.data.state.goals,['Keep my saved goals']);
});

test('letter, review, profile and achievement entry behavior is unchanged',()=>{
  const h=navigation(),p=mine(h);
  p.tap('letter');p.tap('history');p.page.openProfile();
  p.page.openAchievement({currentTarget:{dataset:{key:'growth'}}});
  assert.deepEqual(p.panels,['letter','history','profile','growth']);
  assert.equal(h.calls.length,0);
});

test('nonmembers keep the existing membership gate even when invoking the hidden handler',()=>{
  const h=navigation(),p=mine(h,false);p.tap('goals');
  assert.deepEqual(p.panels,['goals']);
  assert.equal(h.calls.length,0);
});
