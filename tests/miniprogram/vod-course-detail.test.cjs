const test=require('node:test');
const assert=require('node:assert/strict');
const vm=require('node:vm');
const fs=require('node:fs');
const source=fs.readFileSync(require.resolve('../../miniprogram/pages/course-detail/course-detail.js'),'utf8');
function pageFixture(){
  let definition;const requests=[],plays=[],timers=new Map(),toasts=[];let nextTimer=0;
  let response={url:'https://media.example/course.m3u8',format:'m3u8',canDownload:false,expiresAt:new Date(Date.now()+600000).toISOString()};
  const sandbox={Page:p=>definition=p,require:name=>name.endsWith('media-playback')?{playback:async(...args)=>{plays.push(args);return typeof response==='function'?response():response;}}:name.endsWith('request')?{request:async(path)=>{requests.push(path);return {position:12};}}:name.endsWith('errorMap')?{toast:v=>toasts.push(v)}:{},wx:{createVideoContext:()=>({pause(){},play(){},seek(){},playbackRate(){}})},setTimeout:fn=>{const id=++nextTimer;timers.set(id,fn);return id;},clearTimeout:id=>timers.delete(id),Promise,Date,Number,String,Object,isFinite};
  vm.runInNewContext(source,sandbox);
  const page={...definition,data:{...definition.data,course:{id:7,sourceType:'VOD',vodAssetId:'asset'},id:7},setData(values,done){Object.assign(this.data,values);if(done)done();}};
  const flush=()=>new Promise(resolve=>setImmediate(resolve));
  return {page,plays,requests,timers,toasts,flush,setResponse:value=>response=value};
}
test('VOD opens without a static URL and preserves default download denial',async()=>{
  const f=pageFixture();f.page.playVideo();await f.flush();assert.equal(f.page.data.videoShow,true);assert.equal(f.page.data.videoCanDownload,false);assert.equal(f.plays[0][0],7);assert.equal(f.timers.size,1);
  f.page.downloadVideo();assert.equal(f.plays.length,1);assert.equal(f.toasts.length,1);
});
test('HLS failure requests MP4 once and restores progress and rate',async()=>{
  const f=pageFixture();f.page.playVideo();await f.flush();f.page.lastPosition=21;f.page.data.videoRate=1.5;f.page.data.videoPlaying=true;
  f.setResponse({url:'https://media.example/course.mp4',format:'mp4',canDownload:false});f.page.videoError();await f.flush();
  assert.equal(f.plays[1][2],'mp4');assert.equal(f.page.videoResume.position,21);assert.equal(f.page.videoResume.rate,1.5);
  f.page.videoError();await f.flush();assert.equal(f.plays.length,2);assert.equal(f.page.data.videoFailed,true);
});
test('closing during a pending renewal never restores stale video or timers',async()=>{
  const f=pageFixture();f.page.playVideo();await f.flush();let finish;f.setResponse(()=>new Promise(r=>finish=r));f.page.refreshVideoAddress(false);await f.flush();f.page.closeVideo();finish({url:'https://media.example/stale.mp4',expiresAt:new Date(Date.now()+600000).toISOString()});await f.flush();
  assert.equal(f.page.data.videoShow,false);assert.equal(f.page.data.videoUrl,'');assert.equal(f.timers.size,0);
});
test('page hide invalidates a pending renewal and clears timers',async()=>{
  const f=pageFixture();f.page.playVideo();await f.flush();let finish;f.setResponse(()=>new Promise(r=>finish=r));f.page.refreshVideoAddress(false);await f.flush();f.page.onHide();finish({url:'https://media.example/stale.mp4',expiresAt:new Date(Date.now()+600000).toISOString()});await f.flush();
  assert.notEqual(f.page.data.videoUrl,'https://media.example/stale.mp4');assert.equal(f.timers.size,0);
});

test('unavailable course blocks playback and download without network calls',async()=>{
  const f=pageFixture();f.page.data.course.videoAvailable=false;f.page.playVideo();f.page.downloadVideo();await f.flush();
  assert.equal(f.plays.length,0);assert.equal(f.page.data.videoShow,false);assert.equal(f.timers.size,0);
});

test('unassociated course never requests playback, download or renewal',async()=>{
  for(const course of [{id:7,sourceType:'NONE'},{id:7,hasVideo:false,sourceType:'EXTERNAL'},{}]){
    const f=pageFixture();f.page.data.course=course;
    f.page.playVideo();f.page.downloadVideo();await f.page.refreshVideoAddress(false);await f.flush();
    assert.equal(f.plays.length,0);assert.equal(f.page.data.videoShow,false);assert.equal(f.timers.size,0);
  }
});

test('removing the course or its video closes an active player and clears timers',async()=>{
  const f=pageFixture();f.page.updatePosts=()=>{};f.page.data.doneMap={};
  f.page.playVideo();await f.flush();assert.equal(f.page.data.videoShow,true);
  f.page.applyState({config:{courses:[{id:7,sourceType:'NONE',hasVideo:false}]},posts:[]});
  assert.equal(f.page.data.videoShow,false);assert.equal(f.timers.size,0);
  f.page.applyState({config:{courses:[]},posts:[]});assert.equal(f.page.data.videoUrl,'');
});

test('stable unavailable error on opening keeps course and stops retries',async()=>{
  const f=pageFixture();f.setResponse(()=>{throw Object.assign(new Error('视频暂不可用'),{code:'vod_video_unavailable',status:410});});
  f.page.playVideo();await f.flush();assert.equal(f.page.data.course.id,7);assert.equal(f.page.data.course.videoAvailable,false);
  assert.equal(f.page.data.videoShow,false);assert.equal(f.page.videoOpening,false);assert.equal(f.timers.size,0);assert.equal(f.requests.length,0);
  f.page.playVideo();f.page.videoError();await f.flush();assert.equal(f.plays.length,1);
});

test('unavailable renewal closes player and removes every animation or renewal timer',async()=>{
  const f=pageFixture();f.page.playVideo();await f.flush();
  f.setResponse(()=>{throw Object.assign(new Error('视频暂不可用'),{code:'vod_video_unavailable',status:503});});
  await f.page.refreshVideoAddress(false);await f.flush();
  assert.equal(f.page.data.videoShow,false);assert.equal(f.page.data.videoUrl,'');assert.equal(f.page.data.course.videoAvailable,false);assert.equal(f.timers.size,0);
  await f.page.refreshVideoAddress(true);assert.equal(f.plays.length,2);
});

function applyCourse(f,course){
  f.page.updatePosts=()=>{};f.page.data.doneMap={};
  f.page.applyState({config:{courses:[course]},posts:[]});
}

test('replacing the selected media closes the old player and clears its renewal',async()=>{
  for(const replacement of [
    {id:7,sourceType:'VOD',vodAssetId:'replacement',videoAvailable:true},
    {id:7,sourceType:'UPLOAD',mediaAssetId:'upload-replacement'},
    {id:7,sourceType:'EXTERNAL',url:'https://media.example/replacement.mp4'}
  ]){
    const f=pageFixture();f.page.playVideo();await f.flush();
    applyCourse(f,replacement);
    assert.equal(f.page.data.videoShow,false);
    assert.equal(f.page.data.videoUrl,'');assert.equal(f.timers.size,0);
    assert.equal(f.page.data.course.sourceType,replacement.sourceType);
  }
});

test('refreshing an unchanged media association preserves the active player',async()=>{
  const f=pageFixture();f.page.playVideo();await f.flush();
  const url=f.page.data.videoUrl;
  applyCourse(f,{...f.page.data.course,title:'Updated course description'});
  assert.equal(f.page.data.videoShow,true);assert.equal(f.page.data.videoUrl,url);assert.equal(f.timers.size,1);
});

test('a late opening response for replaced media cannot open it or record a view',async()=>{
  const f=pageFixture();let finish;f.setResponse(()=>new Promise(resolve=>finish=resolve));
  f.page.playVideo();await f.flush();
  applyCourse(f,{id:7,sourceType:'VOD',vodAssetId:'replacement',videoAvailable:true});
  finish({url:'https://media.example/old.mp4'});await f.flush();
  assert.equal(f.page.data.videoShow,false);assert.equal(f.page.data.videoUrl,'');
  assert.equal(f.requests.length,0);assert.equal(f.page.videoOpening,false);assert.equal(f.timers.size,0);
});

test('a late unavailable renewal cannot mark a newly selected video unavailable',async()=>{
  const f=pageFixture();f.page.playVideo();await f.flush();let fail;
  f.setResponse(()=>new Promise((resolve,reject)=>fail=reject));const old=f.page.refreshVideoAddress(false);await f.flush();
  applyCourse(f,{id:7,sourceType:'VOD',vodAssetId:'replacement',videoAvailable:true});
  f.setResponse({url:'https://media.example/replacement.mp4',format:'mp4'});f.page.playVideo();await f.flush();
  fail(Object.assign(new Error('Old video deleted'),{code:'vod_video_unavailable',status:410}));await old;await f.flush();
  assert.equal(f.page.data.course.videoAvailable,true);assert.equal(f.page.data.videoShow,true);
  assert.equal(f.page.data.videoUrl,'https://media.example/replacement.mp4');assert.equal(f.toasts.length,0);
});

test('a late successful renewal cannot replace a newly selected video or its timer',async()=>{
  const f=pageFixture();f.page.playVideo();await f.flush();let finish;
  f.setResponse(()=>new Promise(resolve=>finish=resolve));const old=f.page.refreshVideoAddress(false);await f.flush();
  applyCourse(f,{id:7,sourceType:'VOD',vodAssetId:'replacement',videoAvailable:true});
  f.setResponse({url:'https://media.example/replacement.mp4',format:'mp4',expiresAt:new Date(Date.now()+600000).toISOString()});
  f.page.playVideo();await f.flush();const renewal=f.page.videoRenewTimer;
  finish({url:'https://media.example/stale.mp4',format:'m3u8',expiresAt:new Date(Date.now()+120000).toISOString()});await old;await f.flush();
  assert.equal(f.page.data.videoUrl,'https://media.example/replacement.mp4');assert.equal(f.page.videoFormat,'mp4');
  assert.equal(f.page.videoRenewTimer,renewal);assert.equal(f.timers.size,1);assert.equal(f.page.data.videoShow,true);
});

test('returning to the page waits for current course state before renewing',async()=>{
  const f=pageFixture();f.page.playVideo();await f.flush();let finish;
  f.page.loadMember=()=>new Promise(resolve=>finish=()=>{applyCourse(f,{id:7,sourceType:'VOD',vodAssetId:'replacement',videoAvailable:true});resolve();});
  const showing=f.page.onShow();await f.flush();assert.equal(f.plays.length,1);
  finish();await showing;await f.flush();assert.equal(f.plays.length,1);assert.equal(f.page.data.videoShow,false);
});

test('a hidden page never renews after its earlier state refresh finishes',async()=>{
  const f=pageFixture();f.page.playVideo();await f.flush();let finish;
  f.page.loadMember=()=>new Promise(resolve=>finish=resolve);
  const showing=f.page.onShow();f.page.onHide();finish();await showing;await f.flush();
  assert.equal(f.plays.length,1);assert.equal(f.timers.size,0);
});
