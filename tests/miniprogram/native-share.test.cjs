const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const root=path.resolve(__dirname,'../../miniprogram');
const source=name=>fs.readFileSync(path.join(root,name),'utf8');
const plain=value=>JSON.parse(JSON.stringify(value));
const tick=()=>new Promise(resolve=>setImmediate(resolve));

function sharing(wx={}){
  const module={exports:{}};
  vm.runInNewContext(source('utils/native-share.js'),{module,wx});
  return module.exports;
}
function pageHarness(name,detail=async()=>({id:42,title:'公开课程',type:'course',blocks:[]})){
  let definition,memberLoads=0;
  const menus=[],app={globalData:{}};
  const share=sharing({showShareMenu:o=>menus.push({action:'show',...plain(o)}),hideShareMenu:o=>menus.push({action:'hide',...plain(o)})});
  vm.runInNewContext(source('pages/'+name+'/'+name+'.js'),{
    Page:d=>definition=d,getApp:()=>app,wx:{},clearTimeout,
    require:name=>name.endsWith('/native-share')?share:name.endsWith('/public-content')?{detail}:{}
  });
  const page={...definition,data:plain(definition.data),setData(p){Object.assign(this.data,p);},loadMember(){memberLoads++;}};
  return {page,menus,share,app,memberLoads:()=>memberLoads};
}

test('native share covers are packaged PNGs with chat and timeline aspect ratios',()=>{
  for(const [filename,width,height] of [['share-cover.png',1000,800],['share-square.png',800,800]]){
    const file=fs.readFileSync(path.join(root,'assets',filename));
    assert.equal(file.subarray(0,8).toString('hex'),'89504e470d0a1a0a');
    assert.equal(file.readUInt32BE(16),width);assert.equal(file.readUInt32BE(20),height);
    assert.ok(file.length<200000,'Keep the main package share assets small');
  }
});

test('generic shares are deterministic and never capture caller or member state',()=>{
  const share=sharing(),value=share.home.call({data:{token:'secret',phone:'private',profile:{name:'Member'}}});
  assert.deepEqual(plain(value),{title:'只管去做成长会',path:'/pages/index/index',imageUrl:'/assets/share-cover.png'});
  value.title='changed';assert.equal(share.home().title,'只管去做成长会');
});

test('list routes and timeline queries only accept the public content type whitelist',()=>{
  const share=sharing();
  for(const input of ['course','qa','all',undefined,'course&token=secret','/member/posts',{},['qa']]){
    const type=input==='course'||input==='qa'?input:'all';
    assert.equal(share.list(input).path,'/pages/public-list/public-list?type='+type);
    assert.deepEqual(Object.keys(share.list(input)).sort(),['imageUrl','path','title']);
    const timeline=share.listTimeline(input);
    assert.equal(timeline.query,'type='+type);assert.equal(timeline.path,undefined);
    assert.equal(timeline.imageUrl,'/assets/share-square.png');
  }
});

test('article shares use a public ID and fixed cover, not body, remote image or private fields',()=>{
  const share=sharing(),item={id:'42',title:'  公开\n课程  ',type:'course',coverUrl:'https://private/token',phone:'private',token:'secret',blocks:[{text:'body'}]};
  assert.deepEqual(plain(share.article(item)),{id:'42',title:'公开 课程'});
  assert.deepEqual(plain(share.detail(item)),{title:'公开 课程',path:'/pages/public-detail/public-detail?id=42',imageUrl:'/assets/share-cover.png'});
  assert.deepEqual(plain(share.detailTimeline(item)),{title:'公开 课程',query:'id=42',imageUrl:'/assets/share-square.png'});
  assert.equal(Array.from(share.article({id:1,title:'学'.repeat(100)}).title).length,80);
});

test('invalid content IDs cannot inject share parameters and fall back to generic metadata',()=>{
  const share=sharing();
  for(const id of [undefined,null,0,-1,1.5,'01','42&token=secret','/member/42','9'.repeat(20)]){
    assert.equal(share.article({id,title:'private'}),null);
    assert.deepEqual(plain(share.detail({id})),plain(share.home()));
    assert.equal(share.detailTimeline({id}).query,'');
  }
  assert.equal(share.article(null),null);
});

test('menu setup explicitly limits member-capable pages to friend sharing',()=>{
  const menus=[],share=sharing({showShareMenu:o=>menus.push(['show',plain(o)]),hideShareMenu:o=>menus.push(['hide',plain(o)])});
  share.enable(false);share.enable(true);share.disable();
  assert.deepEqual(menus,[['hide',{menus:['shareTimeline']}],['show',{menus:['shareAppMessage']}],['show',{menus:['shareAppMessage','shareTimeline']}],['hide',{menus:['shareAppMessage','shareTimeline']}]]);
  assert.doesNotThrow(()=>{sharing().enable(true);sharing().disable();});
});

for(const [name,route] of [['index','/pages/index/index'],['courses','/pages/public-list/public-list?type=course'],['qa','/pages/public-list/public-list?type=qa'],['mine','/pages/index/index']]){
  test(name+' registers native sharing without changing member loading or exposing the current page',()=>{
    const h=pageHarness(name);h.page.data.profile={phone:'private',nickname:'secret'};h.page.data.uiPost={id:56};
    h.page.onShow();assert.equal(h.memberLoads(),1);assert.equal(h.page.onShareAppMessage().path,route);
    assert.equal(h.page.onShareTimeline,undefined);
    assert.deepEqual(h.menus,[{action:'hide',menus:['shareTimeline']},{action:'show',menus:['shareAppMessage']}]);
    assert.equal(JSON.stringify(h.page.onShareAppMessage()).includes('private'),false);
  });
}

test('public lists support friend and timeline shares without copying search or login parameters',()=>{
  const h=pageHarness('public-list');
  h.page.onLoad({type:'qa',q:'private search',token:'secret',post:45});h.page.onShow();
  assert.equal(h.page.onShareAppMessage().path,'/pages/public-list/public-list?type=qa');
  assert.equal(h.page.onShareTimeline().query,'type=qa');
  assert.deepEqual(h.menus,[{action:'show',menus:['shareAppMessage','shareTimeline']}]);
  h.page.onLoad();assert.equal(h.page.data.type,'all');
  h.page.onLoad({type:'qa&openid=secret'});assert.equal(h.page.data.type,'all');
});

test('public details only enable sharing after a successful public fetch',async()=>{
  let resolve;const h=pageHarness('public-detail',()=>new Promise(r=>resolve=r));
  h.page.onLoad({id:'42',token:'secret'});h.page.onShow();
  assert.equal(h.page.onShareAppMessage().path,'/pages/index/index');
  assert.equal(h.menus.some(m=>m.action==='show'),false);
  resolve({id:42,title:'公开课',type:'course',blocks:[]});await tick();
  assert.equal(h.page.onShareAppMessage().path,'/pages/public-detail/public-detail?id=42');
  assert.equal(h.page.onShareTimeline().query,'id=42');
  assert.deepEqual(h.menus.at(-1),{action:'show',menus:['shareAppMessage','shareTimeline']});
});

test('native share callbacks retain only public metadata across hide and revalidate on return',async()=>{
  let count=0;const h=pageHarness('public-detail',async()=>{if(count++)throw Object.assign(new Error('missing'),{status:404});return {id:42,title:'公开课',blocks:[{text:'full body'}]};});
  h.page.onLoad({id:'42'});h.page.onShow();await tick();h.page.onHide();
  assert.equal(h.page.data.item,null);assert.deepEqual(plain(h.page.shareArticle),{id:'42',title:'公开课'});
  assert.equal(h.page.onShareAppMessage().title,'公开课');assert.equal(h.page.onShareTimeline().query,'id=42');
  h.page.onShow();assert.equal(h.page.shareArticle,null);await tick();
  assert.equal(h.page.data.error,'内容不存在或已下架');assert.equal(h.page.onShareAppMessage().path,'/pages/index/index');
  assert.equal(h.page.onShareTimeline().query,'');assert.equal(h.menus.at(-1).action,'hide');
});

test('stale public responses cannot restore sharing after hiding or a newer failed request',async()=>{
  const responses=[];const h=pageHarness('public-detail',()=>new Promise((resolve,reject)=>responses.push({resolve,reject})));
  h.page.onLoad({id:'42'});h.page.onShow();h.page.onHide();responses.shift().resolve({id:42,title:'old'});await tick();
  assert.equal(h.page.shareArticle,null);assert.equal(h.menus.some(m=>m.action==='show'),false);
  h.page.onShow();const old=responses.shift();const latest=h.page.load();responses.shift().reject(Object.assign(new Error('offline'),{status:503}));await latest;
  old.resolve({id:42,title:'stale'});await tick();
  assert.equal(h.page.shareArticle,null);assert.equal(h.page.data.error,'offline');assert.equal(h.menus.at(-1).action,'hide');
});

test('unloading clears article metadata and invalid public responses do not enable sharing',async()=>{
  const h=pageHarness('public-detail',async()=>({id:'42&token=secret',title:'bad'}));
  h.page.onLoad();h.page.onShow();await tick();assert.equal(h.page.shareArticle,null);assert.equal(h.menus.some(m=>m.action==='show'),false);
  h.page.shareArticle={id:'42',title:'old'};h.page.onUnload();assert.equal(h.page.shareArticle,null);
});

test('private QA, profile, video and verification pages remain outside native sharing',()=>{
  for(const name of ['qa-detail','profile','video','member-verify']){
    assert.doesNotMatch(source('pages/'+name+'/'+name+'.js'),/onShareAppMessage|onShareTimeline|native-share/);
  }
});
test('course pages share only an explicitly selected visible post, never course details',()=>{
  const share=sharing(),data={uiPost:{id:5,private:false},state:{posts:[{id:6,private:true},{id:7,hidden:true}]}};
  const event=id=>({from:'button',target:{dataset:{postId:id}}});
  assert.equal(share.postEvent(event(5),data).path,'/pages/index/index?post=5');
  for(const id of [6,7,8,'5&token=secret'])assert.equal(share.postEvent(event(id),data),null);
  assert.equal(share.postEvent({from:'menu'},data),null);
  assert.match(source('pages/course-detail/course-detail.js'),/onShareAppMessage/);
  assert.doesNotMatch(source('pages/course-detail/course-detail.js'),/onShareTimeline/);
});
