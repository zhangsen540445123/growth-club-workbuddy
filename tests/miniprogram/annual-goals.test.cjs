const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');

function sheet(){
  let definition,token='alice-token';const calls=[],events=[],messages=[],modals=[];
  vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../../miniprogram/components/member-overlays/annual-goals.js'),'utf8'),{
    module:{exports:{}},
    Behavior:value=>{definition=value;return value;},
    require:name=>name.endsWith('/request')?{getToken:()=>token,request:(url,options)=>new Promise((resolve,reject)=>calls.push({url,options,resolve,reject}))}:{toast:value=>messages.push(value)},
    wx:{showModal:options=>modals.push(options)}
  });
  const component={data:{...definition.data,goals:Array(9).fill(''),state:{profile:{userId:'alice'},goals:['Local','','','','','','','',''],goalsYear:2026},screen:'goals',saving:false,goalLabels:['Study','Experience','Relax','Family','State','Work','Social','Finance','Health']},
    setData(value){Object.assign(this.data,JSON.parse(JSON.stringify(value)));},triggerEvent(...value){events.push(value);},close(){this.data.screen='';definition.observers.screen.call(this,'');}};
  Object.assign(component,definition.methods);
  return {component,calls,events,messages,modals,definition,setToken:value=>{token=value;}};
}
function result(overrides={}){return {year:2026,localGoals:['Local','','','','','','','',''],cells:[{key:'study',goals:[]},{key:'experience',goals:[{id:'external',title:'Remote'}]}],remoteStatus:'ok',...overrides};}

test('opening shows local text immediately and remote goals only in blank cells',async()=>{
  const {component:s,calls}=sheet();const pending=s.openAnnualGoals();assert.equal(s.data.goals[0],'Local');assert.equal(s.data.goalsLoading,true);assert.equal(calls[0].options.timeout,8000);
  calls[0].resolve(result());await pending;assert.equal(s.data.goalCells[0].text,'Local');assert.equal(s.data.goalCells[1].goals[0].title,'Remote');assert.equal(s.data.goals[1],'');assert.equal(s.data.goalsLoading,false);
});
test('editing while loading prevents late replies overwriting local input',async()=>{
  const {component:s,calls}=sheet();const pending=s.openAnnualGoals();s.beginGoalEdit();s.data.goals[0]='Unsaved';calls[0].resolve(result());await pending;assert.equal(s.data.goals[0],'Unsaved');assert.equal(s.data.goalsEditing,true);assert.equal(s.data.goalsLoading,false);
});
test('closing and reopening discards the older response',async()=>{
  const {component:s,calls}=sheet();const old=s.openAnnualGoals();s.close();s.data.screen='goals';const latest=s.openAnnualGoals();
  calls[1].resolve(result({localGoals:['Latest']}));await latest;calls[0].resolve(result({localGoals:['Old']}));await old;assert.equal(s.data.goals[0],'Latest');
});
test('switching login cannot display previous account external goals',async()=>{
  const {component:s,calls,setToken}=sheet();const pending=s.openAnnualGoals();setToken('bob-token');s.data.state.profile.userId='bob';calls[0].resolve(result({localGoals:['Private Alice']}));await pending;assert.notEqual(s.data.goals[0],'Private Alice');
});
test('external failure keeps local editing usable and distinguishes retry',async()=>{
  const {component:s,calls}=sheet();const pending=s.openAnnualGoals();calls[0].resolve(result({remoteStatus:'auth_failed',cells:[]}));await pending;
  assert.equal(s.data.goals[0],'Local');assert.equal(s.data.goalsRetry,true);assert.equal(s.data.goalsLoading,false);s.beginGoalEdit();assert.equal(s.data.goalsEditing,true);
});
test('save sends nine local strings and year, never remote goals',async()=>{
  const {component:s,calls,events}=sheet();const opened=s.openAnnualGoals();calls[0].resolve(result());await opened;s.beginGoalEdit();s.data.goals[0]='Changed';
  const saved=s.saveAnnualGoals();assert.equal(calls[1].url,'/member/archive');assert.deepEqual(JSON.parse(JSON.stringify(calls[1].options.data)),{kind:'goals',year:2026,value:['Changed','','','','','','','','']});
  calls[1].resolve({ok:true});await saved;assert.equal(events[0][0],'done');assert.equal(s.data.screen,'');
});
test('failed save preserves unsaved content and cross-year requires explicit confirmation',async()=>{
  const {component:s,calls,modals}=sheet();s.data.goalsYear=2026;s.data.goalsEditing=true;s.data.goals=['Draft'];
  const saved=s.saveAnnualGoals();calls[0].reject(Object.assign(new Error('year changed'),{code:'goals_year_changed'}));await saved;
  assert.equal(s.data.goals[0],'Draft');assert.equal(s.data.goalsYearChanged,true);assert.equal(s.data.saving,false);
  const confirm=s.confirmGoalYear();calls[1].resolve(result({year:2027}));await confirm;assert.equal(s.data.goalsYear,2026);modals[0].success({confirm:true});assert.equal(s.data.goalsYear,2027);assert.equal(s.data.goals[0],'Draft');assert.equal(s.data.goalsYearChanged,false);
});
test('cancelling local edits reloads saved local text and external content',async()=>{
  const {component:s,calls}=sheet();s.data.goalsEditing=true;s.data.goals[0]='Unsaved';const pending=s.cancelGoalEdit();assert.equal(s.data.goals[0],'Local');calls[0].resolve(result());await pending;assert.equal(s.data.goalCells[1].goals[0].title,'Remote');
});

test('an older save cannot close a reopened editor',async()=>{
  const {component:s,calls,events}=sheet();s.data.goalsYear=2026;s.beginGoalEdit();const saved=s.saveAnnualGoals();s.close();s.data.screen='goals';s.data.saving=false;
  const opened=s.openAnnualGoals();calls[1].resolve(result());await opened;s.beginGoalEdit();s.data.goals[0]='New draft';calls[0].resolve({ok:true});await saved;
  assert.equal(s.data.screen,'goals');assert.equal(s.data.goals[0],'New draft');assert.equal(s.data.goalsEditing,true);assert.equal(events.length,0);
});

test('reopening while loading starts a fresh request and releases stale save state',async()=>{
  const {component:s,calls}=sheet();const old=s.openAnnualGoals();s.data.saving=true;const latest=s.openAnnualGoals();
  assert.equal(calls.length,2);assert.equal(s.data.saving,false);calls[1].resolve(result({localGoals:['Latest']}));await latest;
  calls[0].resolve(result({localGoals:['Old']}));await old;assert.equal(s.data.goals[0],'Latest');
});
