const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const source=fs.readFileSync(require.resolve('../../admin-web/src/views/Members.vue'),'utf8');

function harness({confirmed=true,post=async()=>({ok:true})}={}){
  const busy={value:false},calls=[],events=[],messages=[],confirmations=[];
  const actions=source.match(/async function (?:activate|deactivate)\(item\)[\s\S]*?(?=async function exportCsv)/)[0];
  const {activate,deactivate}=vm.runInNewContext(actions+';({activate,deactivate})',{
    busy,confirm:message=>{confirmations.push(message);return confirmed;},
    api:{post:async(...args)=>{calls.push(args);return post(...args);}},
    emit:event=>events.push(event),alert:message=>messages.push(message)
  });
  return {activate,deactivate,busy,calls,events,messages,confirmations};
}
const member={userId:'original-member',displayName:'Member fixture',contact:'13900009460',role:'member',status:'expired'};

test('reactivation only updates the original member status and checks its phone',async()=>{
  const h=harness();await h.activate(member);
  assert.equal(h.calls.length,1);
  assert.equal(h.calls[0][0],'/admin/members');
  assert.deepEqual(JSON.parse(JSON.stringify(h.calls[0][1])),{user_id:member.userId,contact:member.contact,status:'active'});
  assert.deepEqual(h.events,['refresh']);
  assert.equal(h.busy.value,false);
});
test('canceling reactivation makes no request or refresh',async()=>{
  const h=harness({confirmed:false});await h.activate(member);
  assert.equal(h.confirmations.length,1);assert.deepEqual(h.calls,[]);assert.deepEqual(h.events,[]);
});
test('busy state prevents duplicate reactivation and deactivation',async()=>{
  let finish;const h=harness({post:()=>new Promise(resolve=>finish=resolve)});
  const pending=h.activate(member);assert.equal(h.busy.value,true);
  await h.activate(member);await h.deactivate(member);
  assert.equal(h.calls.length,1);assert.equal(h.confirmations.length,1);
  finish({ok:true});await pending;assert.equal(h.busy.value,false);
});
test('failed reactivation displays the error and allows retry without fake refresh',async()=>{
  const h=harness({post:async()=>{throw new Error('Conflict fixture');}});await h.activate(member);
  assert.deepEqual(h.messages,['Conflict fixture']);assert.deepEqual(h.events,[]);assert.equal(h.busy.value,false);
});
test('active-member deactivation keeps its original endpoint',async()=>{
  const h=harness();await h.deactivate({...member,userId:'member/with space',status:'active'});
  assert.equal(h.calls[0][0],'/admin/members/member%2Fwith%20space/deactivate');
  assert.deepEqual(h.events,['refresh']);assert.equal(h.busy.value,false);
});
