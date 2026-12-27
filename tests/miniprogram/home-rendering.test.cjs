const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const model=require('../../miniprogram/utils/ui-model');
const root=path.resolve(__dirname,'../../miniprogram');
function home(options={}){
  let definition,token='member-a';const requests=[],patches=[];
  const app={globalData:{state:{}}};
  vm.runInNewContext(fs.readFileSync(path.join(root,'pages/index/index.js'),'utf8'),{
    Page:value=>definition=value,getApp:()=>app,wx:{pageScrollTo(){},switchTab(){}},
    require:name=>name.endsWith('/ui-model')?model:name.endsWith('/request')?{getToken:()=>token,request:(url)=>{requests.push(url);return options.request?options.request(url):Promise.resolve({items:[],total:300,hasMore:false});}}:{toast(){}}
  });
  const page={...definition,data:JSON.parse(JSON.stringify(definition.data)),setData(patch,done){patches.push(patch);Object.assign(this.data,patch);if(done)done.call(this);},selectComponent(){return null;}};
  function apply(posts,total=posts.length,uid='member-a'){
    const state={profile:{userId:uid},config:{},posts,postsTotal:total};app.globalData.state=state;page.applyState(state);
  }
  return {page,apply,requests,patches,app,setToken(value){token=value;}};
}
const posts=Array.from({length:300},(_,i)=>({id:i+1,body:'Growth '+i,tag:i%2?'作业打卡':'我要报喜',title:'Course',name:'Member'}));

test('home renders ten of three hundred cached posts and reveals cached batches without a request',async()=>{
  const h=home();h.apply(posts,313);
  assert.equal(h.page.data.visiblePosts.length,10);assert.equal(h.page.data.hasMore,true);
  assert.equal(h.page.data.posts,undefined);assert.equal(h.patches.some(p=>Object.hasOwn(p,'posts')),false);
  await h.page.loadMore();assert.equal(h.page.data.visiblePosts.length,20);assert.equal(h.requests.length,0);
  h.apply(posts,313);assert.equal(h.page.data.visiblePosts.length,20);
  for(let i=0;i<28;i++)await h.page.loadMore();
  assert.equal(h.page.data.visiblePosts.length,300);assert.equal(h.requests.length,0);
});

test('only after cached batches does home fetch the next server page and deduplicate results',async()=>{
  const h=home({request:async()=>({items:[posts[299],{id:301,name:'Member',body:'Older',tag:'我要报喜'}],total:301,hasMore:false})});
  h.apply(posts,301);for(let i=0;i<29;i++)await h.page.loadMore();await h.page.loadMore();
  assert.deepEqual(h.requests,['/member/posts?page=11&size=30']);
  assert.equal(h.page.data.visiblePosts.length,301);assert.equal(h.page.data.hasMore,false);assert.equal(h.app.globalData.state.posts.length,301);
});

test('filter and search reset the rendered batch, keep all results reachable and preserve ordering',async()=>{
  const h=home({request:async()=>({items:posts.slice(0,50)})});h.apply(posts);
  await h.page.loadMore();h.page.filterPosts({currentTarget:{dataset:{cat:'作业打卡'}}});
  assert.equal(h.page.data.visiblePosts.length,10);assert.ok(h.page.data.visiblePosts.every(p=>p.tag==='作业打卡'));
  assert.equal(h.page.data.hasMore,true);await h.page.loadMore();assert.equal(h.page.data.visiblePosts.length,20);
  await h.page.searchAll('Growth');assert.equal(h.page.data.visiblePosts.length,10);assert.equal(h.page.data.hasMore,true);
  for(let i=0;i<4;i++)await h.page.loadMore();assert.equal(h.page.data.visiblePosts.length,50);assert.equal(h.page.data.hasMore,false);
  h.page.clearSearch();assert.equal(h.page.data.visiblePosts.length,10);
  const pinned=[...posts.slice(0,2),{...posts[2],pinned:true}];h.apply(pinned);assert.equal(h.page.data.visiblePosts[0].id,3);
});

test('locating an old post makes that post reachable without rendering all previous posts',async()=>{
  const h=home({request:async()=>posts[299]});h.apply(posts);await h.page.locatePost(300);
  assert.equal(h.page.data.visiblePosts.length,10);assert.equal(h.page.data.visiblePosts[0].id,300);
  assert.equal(new Set(h.page.data.visiblePosts.map(p=>p.id)).size,10);
});

test('a late history response cannot mix posts into another account',async()=>{
  let resolve;const h=home({request:()=>new Promise(r=>resolve=r)});h.apply(posts.slice(0,10),60);
  const pending=h.page.loadMore();h.setToken('member-b');h.apply([{id:900,name:'B'}],1,'member-b');
  resolve({items:[{id:31}],total:60,hasMore:false});await pending;
  assert.equal(h.app.globalData.state.posts[0].id,900);assert.equal(h.page.data.visiblePosts.length,1);
  assert.equal(h.page.data.visiblePosts[0].id,900);
});

test('feed photos and avatars are lazy and only failed loading exposes a retry button',()=>{
  for(const file of ['components/post-card/index.wxml','components/member-avatar/index.wxml'])assert.match(fs.readFileSync(path.join(root,file),'utf8'),/lazy-load="\{\{true\}\}"/);
  const markup=fs.readFileSync(path.join(root,'pages/index/index.wxml'),'utf8');
  assert.match(markup,/wx:if="\{\{hasMore&&loadMoreError\}\}"[^>]*bindtap="loadMore"/);
  assert.equal(JSON.parse(fs.readFileSync(path.join(root,'pages/index/index.json'),'utf8')).onReachBottomDistance,160);
});

test('reaching the bottom automatically appends ten cached posts and stops after the last batch',async()=>{
  const h=home();h.apply(posts.slice(0,25));
  await h.page.onReachBottom();assert.equal(h.page.data.visiblePosts.length,20);
  await h.page.onReachBottom();assert.equal(h.page.data.visiblePosts.length,25);assert.equal(h.page.data.hasMore,false);
  await h.page.onReachBottom();assert.equal(h.page.data.visiblePosts.length,25);assert.equal(h.requests.length,0);
});

test('overlapping bottom events share the pending request and a failed page requires explicit retry',async()=>{
  let resolve,reject;const h=home({request:()=>new Promise((yes,no)=>{resolve=yes;reject=no;})});h.apply(posts.slice(0,10),40);
  const first=h.page.onReachBottom();h.page.onReachBottom();assert.equal(h.requests.length,1);
  reject(new Error('offline'));await first;assert.equal(h.page.data.loadMoreError,true);assert.equal(h.page.data.visiblePosts.length,10);
  await h.page.onReachBottom();assert.equal(h.requests.length,1);
  const retry=h.page.loadMore();resolve({items:posts.slice(10,40),total:40,hasMore:false});await retry;
  assert.equal(h.page.data.visiblePosts.length,20);assert.equal(h.page.data.loadMoreError,false);assert.equal(h.page.data.hasMore,true);
});

test('changing or clearing search restores automatic loading after an earlier page failed',async()=>{
  for(const action of ['searchCurrent','searchAll','clearSearch']){
    let failed=false;const h=home({request:async url=>{
      if(url.includes('/search?'))return {items:posts.slice(0,30)};
      if(!failed){failed=true;throw new Error('offline');}
      return {items:posts.slice(10,30),total:30,hasMore:false};
    }});
    h.apply(posts.slice(0,10),30);await h.page.onReachBottom();assert.equal(h.page.data.loadMoreError,true);
    await h.page[action]('Growth');assert.equal(h.page.data.loadMoreError,false);
    await h.page.onReachBottom();assert.equal(h.page.data.visiblePosts.length,20);
  }
});

test('a filtered page skips nonmatching remote pages until its next ten posts are ready',async()=>{
  const first=posts.filter(p=>p.tag==='作业打卡').slice(0,10),older=posts.filter(p=>p.tag==='作业打卡').slice(10,20);
  const h=home({request:async url=>url.includes('page=2&')?{items:[{id:1001,tag:'我要报喜'}],total:70,hasMore:true}:{items:older,total:70,hasMore:false}});
  h.apply(first,70);h.page.filterPosts({currentTarget:{dataset:{cat:'作业打卡'}}});
  await h.page.onReachBottom();assert.equal(h.requests.length,2);assert.equal(h.page.data.visiblePosts.length,20);
  assert.equal(h.page.data.hasMore,false);assert.equal(h.page.feedLimit,20);
});

test('a category absent from the cached feed starts loading even without a scrollable post list',async()=>{
  const h=home({request:async()=>({items:[{id:1001,body:'First review',tag:'周复盘'}],total:11,hasMore:false})});
  h.apply(posts.slice(0,10),11);h.page.filterPosts({currentTarget:{dataset:{cat:'周复盘'}}});
  assert.equal(h.requests.length,1);
  await new Promise(resolve=>setImmediate(resolve));
  assert.equal(h.page.data.visiblePosts.length,1);assert.equal(h.page.data.visiblePosts[0].tag,'周复盘');assert.equal(h.page.data.hasMore,false);
});

function appearance(){
  let definition,theme={basePreset:'orange-light-v1.3',iconAtlas:'/atlas.png',tokens:{brand:'#EE7421'},assets:{}};
  let styleCalls=0;const subscribers=new Set();
  vm.runInNewContext(fs.readFileSync(path.join(root,'behaviors/appearance.js'),'utf8'),{
    module:{exports:{}},Behavior:value=>definition=value,
    require:name=>name.endsWith('/appearance-core')?{styleText(){styleCalls++;return '--gcw-brand:'+theme.tokens.brand;}}:{subscribe(fn){subscribers.add(fn);fn(theme);return ()=>subscribers.delete(fn);}}
  });
  function component(icon=false){const patches=[],instance={setData(patch){patches.push(patch);}};if(icon)instance.updateThemeIcon=()=>{};definition.lifetimes.attached.call(instance);return {instance,patches};}
  return {component,definition,subscribers,styleCalls:()=>styleCalls,update(){theme={...theme,basePreset:'forest-original-v1'};for(const fn of subscribers)fn(theme);}};
}

test('theme CSS is calculated once per theme and never copied into atlas icons',()=>{
  const h=appearance(),a=h.component(),b=h.component(),icon=h.component(true);
  assert.equal(h.styleCalls(),1);assert.equal(a.patches[0].themeStyle,b.patches[0].themeStyle);
  assert.deepEqual(Object.keys(icon.patches[0]).sort(),['themeIconAtlas','themePreset']);
  h.update();assert.equal(h.styleCalls(),2);assert.equal(icon.patches.at(-1).themePreset,'forest-original-v1');
});

test('hidden components unsubscribe and reattach without sending the unchanged theme again',()=>{
  const h=appearance(),c=h.component();assert.equal(h.subscribers.size,1);
  h.definition.pageLifetimes.hide.call(c.instance);assert.equal(h.subscribers.size,0);
  h.definition.pageLifetimes.show.call(c.instance);assert.equal(h.subscribers.size,1);assert.equal(c.patches.length,1);
  h.definition.pageLifetimes.hide.call(c.instance);h.update();h.definition.pageLifetimes.show.call(c.instance);
  assert.equal(c.patches.length,2);assert.equal(c.patches.at(-1).themePreset,'forest-original-v1');
  h.definition.lifetimes.detached.call(c.instance);assert.equal(h.subscribers.size,0);
});
