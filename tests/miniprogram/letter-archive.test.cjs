const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const root=path.join(__dirname,'../../miniprogram');

function sheet(options={}){
  let definition,token='alice-token';
  const calls=[],events=[],messages=[],cached=[],downloads=[];
  const state={profile:{userId:'alice'},letter:'Old letter',vision:'old-image'};
  const app={globalData:{state},invalidateRefresh(){},refreshState:async()=>{
    if(options.refreshFailure)throw Error('Refresh failed');
    return app.globalData.state;
  }};
  const uploader={data:{busy:false},uploadPending:async()=>options.upload?options.upload():{path:s.data.visionLocalPath?'new-image':s.data.vision}};
  vm.runInNewContext(fs.readFileSync(path.join(root,'components/member-overlays/letter-archive.js'),'utf8'),{
    Behavior:value=>(definition=value),module:{exports:{}},getApp:()=>app,
    require:name=>{
      if(name.endsWith('/request'))return {getToken:()=>token,request:async(url,input)=>{calls.push({url,...input});if(options.request)return options.request(input);return {ok:true,...input.data};}};
      if(name.endsWith('/errorMap'))return {toast:message=>messages.push(message.message||message)};
      if(name.endsWith('/identityStore'))return {cacheState:value=>cached.push(value)};
      if(name.endsWith('/archive-image'))return {loadArchiveImage:async value=>{downloads.push(value);return 'wxfile://'+value;},invalidateArchiveImage(){}};
      throw Error(name);
    }
  });
  const s={data:{...definition.data,state,screen:'letter',saving:false},setData(value){Object.assign(this.data,value);},selectComponent:()=>uploader,triggerEvent(...event){events.push(event);},close(){this.data.screen='';definition.observers.screen.call(this,'');}};
  Object.assign(s,definition.methods);
  return {s,app,definition,calls,events,messages,cached,uploader,setToken:value=>{token=value;}};
}

test('one combined editor restores the existing letter and single image',async()=>{
  const {s}=sheet();await s.openLetterArchive();
  assert.equal(s.data.letter,'Old letter');assert.equal(s.data.vision,'old-image');assert.equal(s.data.visionPreview,'wxfile://old-image');
  s.inputLetter({detail:{value:'Unsaved'}});s.visionChanged({detail:{localPath:'wxfile://new'}});
  await s.openLetterArchive();assert.equal(s.data.letter,'Old letter');assert.equal(s.data.visionLocalPath,'');
});

test('one save uploads one image and atomically submits both fields',async()=>{
  const {s,calls,events,app}=sheet();await s.openLetterArchive();
  s.inputLetter({detail:{value:'Dear future me'}});s.visionChanged({detail:{localPath:'wxfile://combined',url:'wxfile://combined'}});
  await s.saveLetterArchive();
  assert.equal(calls.length,1);assert.equal(calls[0].url,'/member/archive/letter');
  assert.deepEqual({...calls[0].data},{letter:'Dear future me',vision:'new-image'});
  assert.equal(app.globalData.state.vision,'new-image');assert.equal(app.globalData.state.letter,'Dear future me');
  assert.equal(events.length,1);assert.equal(s.data.screen,'');assert.equal(s.data.saving,false);
});

test('immediately reopening uses the saved app state before parent properties refresh',async()=>{
  const {s,app}=sheet();await s.openLetterArchive();
  app.globalData.state={...app.globalData.state,letter:'Latest saved letter',vision:'latest-image'};
  await s.openLetterArchive();assert.equal(s.data.letter,'Latest saved letter');assert.equal(s.data.vision,'latest-image');
  app.globalData.state={profile:{userId:'bob'},letter:'Other private letter'};
  await s.openLetterArchive();assert.equal(s.data.letter,'Old letter');
});

test('image decoding failure offers retry without clearing the saved path',async()=>{
  const {s}=sheet();await s.openLetterArchive();s.letterImageError();
  assert.equal(s.data.vision,'old-image');assert.equal(s.data.visionPreview,'');assert.equal(s.data.visionLoadFailed,true);
  await s.loadLetterImage();assert.equal(s.data.visionPreview,'wxfile://old-image');assert.equal(s.data.visionLoadFailed,false);
});

test('image removal and text-only records are saved explicitly',async()=>{
  const {s,calls}=sheet();await s.openLetterArchive();s.visionChanged({detail:{path:''}});await s.saveLetterArchive();
  assert.equal(calls[0].data.vision,'');assert.equal(calls[0].data.letter,'Old letter');
});

test('upload failure retains the input and never saves or reports success',async()=>{
  const {s,calls,messages,events}=sheet({upload:async()=>{throw Error('Upload failed');}});await s.openLetterArchive();
  s.visionChanged({detail:{localPath:'wxfile://retry'}});await s.saveLetterArchive();
  assert.equal(s.data.visionLocalPath,'wxfile://retry');assert.equal(calls.length,0);assert.equal(events.length,0);
  assert.deepEqual(messages,['Upload failed']);assert.equal(s.data.screen,'letter');assert.equal(s.data.saving,false);
});

test('save failure keeps uploaded image for retry and never loses the letter',async()=>{
  const {s,messages}=sheet({request:async()=>{throw Error('Save failed');}});await s.openLetterArchive();
  s.visionChanged({detail:{localPath:'wxfile://retry'}});await s.saveLetterArchive();
  assert.equal(s.data.letter,'Old letter');assert.equal(s.data.vision,'new-image');assert.equal(s.data.visionLocalPath,'');
  assert.equal(s.data.screen,'letter');assert.deepEqual(messages,['Save failed']);assert.equal(s.data.saving,false);
});

test('refresh failure distinguishes a saved record and keeps the cache current',async()=>{
  const {s,app,events,messages}=sheet({refreshFailure:true});await s.openLetterArchive();s.inputLetter({detail:{value:'Saved'}});
  await s.saveLetterArchive();assert.equal(app.globalData.state.letter,'Saved');assert.equal(events.length,0);
  assert.deepEqual(messages,['档案已保存，刷新失败，请重新打开确认']);assert.equal(s.data.saving,false);
});

test('a busy image blocks save and duplicate submissions cannot overwrite edits',async()=>{
  let release;const {s,uploader,calls}=sheet({request:()=>new Promise(resolve=>{release=resolve;})});await s.openLetterArchive();
  uploader.data.busy=true;await s.saveLetterArchive();assert.equal(calls.length,0);uploader.data.busy=false;
  const first=s.saveLetterArchive();await new Promise(setImmediate);await s.saveLetterArchive();
  s.inputLetter({detail:{value:'Too late'}});s.visionChanged({detail:{localPath:'Too late'}});
  assert.equal(s.data.letter,'Old letter');assert.equal(calls.length,1);
  release({ok:true,letter:'Old letter',vision:'old-image'});await first;
});

test('account changes during upload prevent saving under another user',async()=>{
  let release;const {s,app,calls,events}=sheet({upload:()=>new Promise(resolve=>{release=resolve;})});await s.openLetterArchive();
  const pending=s.saveLetterArchive();await new Promise(setImmediate);app.globalData.state={profile:{userId:'bob'}};
  release({path:'alice-private-image'});await pending;assert.equal(calls.length,0);assert.equal(events.length,0);
});

test('a stale response cannot close or overwrite a reopened editor',async()=>{
  let release;const {s,events}=sheet({request:()=>new Promise(resolve=>{release=resolve;})});await s.openLetterArchive();
  const pending=s.saveLetterArchive();await new Promise(setImmediate);s.close();s.data.screen='letter';await s.openLetterArchive();s.inputLetter({detail:{value:'New draft'}});
  release({ok:true,letter:'Old',vision:'old-image'});await pending;
  assert.equal(s.data.letter,'New draft');assert.equal(s.data.screen,'letter');assert.equal(events.length,0);
});

test('private image downloads use the owner route and auth; cache is session scoped',async()=>{
  let token='alice';const downloads=[],module={exports:{}};
  vm.runInNewContext(fs.readFileSync(path.join(root,'services/archive-image.js'),'utf8'),{
    module,require:name=>name==='./request'?{getToken:()=>token}:name.endsWith('/config/env')?{currentBaseUrl:()=> 'https://api.example/api'}:{mediaUrl:value=>value},
    wx:{downloadFile:options=>{downloads.push(options);options.success({statusCode:200,tempFilePath:'wxfile://private-'+downloads.length});}}
  });
  const {loadArchiveImage,invalidateArchiveImage}=module.exports,key='a'.repeat(32),url='https://api.example/api/files/public/'+key;
  assert.equal(await loadArchiveImage(url),'wxfile://private-1');await loadArchiveImage(url);assert.equal(downloads.length,1);
  assert.equal(downloads[0].url,'https://api.example/api/files/'+key);assert.equal(downloads[0].header.Authorization,'Bearer alice');
  token='bob';await loadArchiveImage(url);assert.equal(downloads.length,2);invalidateArchiveImage();await loadArchiveImage(url);assert.equal(downloads.length,3);
  assert.equal(await loadArchiveImage('https://outside.example/image.png'),'https://outside.example/image.png');assert.equal(downloads.length,3);
  token='';await assert.rejects(loadArchiveImage(url));
});

test('mine has one letter entry and restores the default artwork on image errors',async()=>{
  let definition;const pending=[];
  vm.runInNewContext(fs.readFileSync(path.join(root,'pages/mine/mine.js'),'utf8'),{
    Page:value=>{definition=value;},require:name=>name.endsWith('/request')?{getToken:()=> 'token'}:name.endsWith('/archive-image')?{loadArchiveImage:()=>new Promise(resolve=>pending.push(resolve)),invalidateArchiveImage(){}}:{}
  });
  const p={...definition,data:{...definition.data},setData(value){Object.assign(this.data,value);}};
  assert.equal(p.data.archives.filter(item=>item.key==='letter').length,1);assert.equal(p.data.archives.some(item=>item.key==='vision'),false);
  p.updateArchiveBackground({profile:{userId:'alice'},vision:'old'});p.updateArchiveBackground({profile:{userId:'alice'},vision:'new'});
  pending[1]('wxfile://new');await new Promise(setImmediate);pending[0]('wxfile://old');await new Promise(setImmediate);
  assert.equal(p.data.archiveBackground,'wxfile://new');p.archiveBackgroundError();assert.equal(p.data.archiveBackground,'');
});
