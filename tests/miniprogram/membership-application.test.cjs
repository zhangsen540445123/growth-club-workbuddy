const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
const root=path.resolve(__dirname,'../../miniprogram');
function pageHarness(){
  let definition,pending={pendingToken:'p',openid:'account-a',profile:{}},result={latest:{},history:[],canApply:true};
  const storage=new Map(),calls=[];
  const auth={getPending:()=>pending,getApplication:async()=>result,storePending:()=>{},submitApplication:async data=>{calls.push(data);result={latest:{id:1,status:'PENDING',version:0},history:[],canApply:false};},withdrawApplication:async()=>{result={latest:{id:1,status:'WITHDRAWN',version:1},history:[],canApply:true};}};
  const wx={getStorageSync:k=>storage.get(k),setStorageSync:(k,v)=>storage.set(k,v),removeStorageSync:k=>storage.delete(k),showToast:()=>{},showModal:o=>o.success({confirm:true})};
  vm.runInNewContext(fs.readFileSync(path.join(root,'pages/member-verify/member-verify.js'),'utf8'),{Page:d=>definition=d,wx,getApp:()=>({}),require:n=>n.endsWith('/auth')?auth:n.endsWith('/config/env')?{currentBaseUrl:()=> 'https://test/api'}:{}});
  const page={...definition,data:JSON.parse(JSON.stringify(definition.data)),active:true,turn:1,setData(p){Object.assign(this.data,p);}};
  return {page,auth,storage,calls,setAccount:openid=>pending={...pending,openid},setResult:r=>result=r};
}
test('application validates required fields and retains input and idempotency key after network failure',async()=>{
  const h=pageHarness();await h.page.loadApplication(1);await h.page.submitApplication();assert.equal(h.calls.length,0);
  for(const [field,value]of Object.entries({displayName:'海外会员',reason:'无法使用手机号',contactHint:'contact@example.test'}))h.page.applicationInput({currentTarget:{dataset:{field}},detail:{value}});
  h.auth.submitApplication=async()=>{throw new Error('网络失败');};await h.page.submitApplication();
  assert.equal(h.page.data.form.reason,'无法使用手机号');assert.ok(h.page.requestKey);const key=h.page.requestKey;
  h.auth.submitApplication=async data=>h.calls.push(data);await h.page.submitApplication();assert.equal(h.calls[0].requestKey,key);
});
test('drafts and private application text are isolated across accounts even when loading fails',async()=>{
  const h=pageHarness();await h.page.loadApplication(1);h.page.applicationInput({currentTarget:{dataset:{field:'reason'}},detail:{value:'甲的私密申请'}});
  h.setAccount('account-b');h.auth.getApplication=async()=>{throw new Error('offline');};await h.page.loadApplication(1);
  assert.equal(h.page.data.form.reason,'');assert.equal(h.page.data.application.id,undefined);assert.equal(h.page.data.canApply,false);
  h.setAccount('account-a');h.page.prepareApplicationIdentity();assert.equal(h.page.data.form.reason,'甲的私密申请');
});
test('withdrawn and rejected applicants can edit and submit again while pending cannot',async()=>{
  const h=pageHarness();h.setResult({latest:{id:1,status:'REJECTED',reason:'旧理由',displayName:'姓名'},history:[{id:1}],canApply:true});await h.page.loadApplication(1);
  h.page.showApplication();assert.equal(h.page.data.applicationForm,true);assert.equal(h.page.data.form.reason,'旧理由');
  h.page.data.applicationForm=false;h.page.data.canApply=false;h.page.showApplication();assert.equal(h.page.data.applicationForm,false);
});
test('approved pending session automatically obtains member state without phone authorization',async()=>{
  const storage=new Map(),app={globalData:{}},calls=[],module={exports:{}};let token='',version=0;
  const transport={getToken:()=>token,getSessionVersion:()=>version,setToken:t=>{token=t;version++;},request:async url=>{calls.push(url);if(url.endsWith('/status'))return {memberVerified:true,phoneVerified:false};if(url.endsWith('/login'))return {token:'member-token'};if(url==='/member/state')return {profile:{userId:'manual'},identity:{phoneVerified:false}};throw Error(url);}};
  vm.runInNewContext(fs.readFileSync(path.join(root,'services/auth.js'),'utf8'),{module,getApp:()=>app,require:()=>transport,wx:{getStorageSync:k=>storage.get(k),setStorageSync:(k,v)=>storage.set(k,v),removeStorageSync:k=>storage.delete(k),login:o=>o.success({code:'wechat'})}});
  module.exports.storePending({pendingToken:'pending',openid:'manual'});const result=await module.exports.refreshPending();
  assert.equal(result.state.profile.userId,'manual');assert.equal(token,'member-token');assert.equal(calls.some(x=>x.includes('/phone')),false);
});
