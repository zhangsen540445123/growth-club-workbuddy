const test=require('node:test');
const assert=require('node:assert/strict');
const {createPoller}=require('../../miniprogram/utils/poller');
test('polling backs off, pauses, and does not resurrect after stop',async()=>{
  let pending,delay,enabled=true,calls=0,release;
  const poller=createPoller(async()=>{calls++;if(calls===1)throw Error('offline');await new Promise(r=>release=r);},()=>enabled,(fn,ms)=>{pending=fn;delay=ms;return fn;},()=>{pending=null;});
  poller.start();assert.equal(delay,30000);
  await pending();assert.equal(calls,1);assert.equal(delay,60000);
  enabled=false;await pending();assert.equal(calls,1);
  enabled=true;const task=pending();assert.equal(calls,2);
  poller.stop();release();await task;assert.equal(pending,null);
  poller.start();assert.equal(delay,30000);poller.stop();
});
