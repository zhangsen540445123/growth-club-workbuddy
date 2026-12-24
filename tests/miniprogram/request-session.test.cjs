const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');

function client(){
  let token='old-token',pending;
  const module={exports:{}};
  vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../../miniprogram/services/request.js'),'utf8'),{
    module,require:()=>({currentBaseUrl:()=> 'https://example.test/api'}),
    wx:{getStorageSync:()=>token,setStorageSync:(_,value)=>{token=value;},removeStorageSync:()=>{token='';},request:options=>{pending=options;}}
  });
  return {api:module.exports,reply:()=>pending.success({statusCode:401,data:{message:'Expired'}})};
}

test('an expired current token is cleared',async()=>{
  const {api,reply}=client();const pending=api.request('/member/annual-goals');reply();await assert.rejects(pending);assert.equal(api.getToken(),'');
});
test('an older annual-goals response cannot clear a new login',async()=>{
  const {api,reply}=client();const pending=api.request('/member/annual-goals');api.setToken('new-token');reply();await assert.rejects(pending);assert.equal(api.getToken(),'new-token');
});
