const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const source=fs.readFileSync(require.resolve('../../admin-web/src/views/Shell.vue'),'utf8');
const loader=source.match(/async function loadState\([\s\S]*?(?=\nasync function refresh)/)[0];
function harness(){
  let resolve,calls=0,canApply=true;
  const auth={token:'original',state:'before'};
  const load=vm.runInNewContext('let refreshTask;'+loader+';loadState',{
    auth,api:{get(){calls++;return new Promise(r=>resolve=r);}},canPoll:()=>canApply
  });
  return {auth,load,resolve:v=>resolve(v),edit:()=>canApply=false,calls:()=>calls};
}
test('background response does not overwrite a form opened during the request',async()=>{
  const h=harness(),pending=h.load(true);h.edit();h.resolve('remote');await pending;assert.equal(h.auth.state,'before');
});
test('refresh shares an active request and ignores a previous account response',async()=>{
  const h=harness(),a=h.load(),b=h.load();assert.equal(h.calls(),1);h.auth.token='new-account';h.resolve('previous-account');await Promise.all([a,b]);assert.equal(h.auth.state,'before');
});
