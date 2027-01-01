const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const root=path.resolve(__dirname,'../../miniprogram');
const source=name=>fs.readFileSync(path.join(root,name),'utf8');
const tick=()=>new Promise(resolve=>setImmediate(resolve));

function authClient(handler){
  const storage=new Map(),calls=[],app={globalData:{}},module={exports:{}};
  let token='',version=0;
  const transport={getToken:()=>token,setToken:value=>{if(token!==value)version++;token=value;},getSessionVersion:()=>version,request:async(url,options)=>{calls.push({url,options});return handler(url,options);}};
  const wx={getStorageSync:k=>storage.get(k),setStorageSync:(k,v)=>storage.set(k,v),removeStorageSync:k=>storage.delete(k),login:o=>o.success({code:'wx-code'}),getUserProfile:()=>assert.fail('Login must not request profile'),showModal:()=>assert.fail('No forced authorization modal'),showToast:()=>{}};
  vm.runInNewContext(source('services/auth.js'),{module,require:()=>transport,getApp:()=>app,wx});
  return {api:module.exports,storage,calls,app,transport,wx};
}
test('WeChat login completes without profile or phone authorization or member requests',async()=>{
  const h=authClient(url=>{assert.equal(url,'/auth/wechat/login');return {pendingToken:'pending',openid:'open',phoneVerified:false,memberVerified:false};});
  const result=await h.api.loginByWechat();assert.equal(result.loggedIn,true);assert.equal(result.requiresPhone,true);assert.equal(h.api.getPending().pendingToken,'pending');assert.deepEqual(Object.keys(h.calls[0].options.data),['code']);
});
test('pending login status remembers phone verification without granting membership',async()=>{
  const h=authClient(()=>({phoneVerified:true,memberVerified:false,memberReason:'not_registered'}));
  h.api.storePending({pendingToken:'p',openid:'o'});const r=await h.api.ensureLogin(false);
  assert.equal(r.loggedIn,true);assert.equal(r.phoneVerified,true);assert.equal(r.memberReason,'not_registered');assert.equal(h.transport.getToken(),'');
});
test('expired pending token becomes anonymous and network failure does not block public mode',async()=>{
  let expired=false;const h=authClient(()=>{throw Object.assign(new Error('offline'),expired?{status:401}:{code:'network'});});
  h.api.storePending({pendingToken:'p',openid:'o'});assert.equal((await h.api.ensureLogin(false)).loggedIn,true);
  expired=true;assert.equal((await h.api.ensureLogin(false)).requiresLogin,true);assert.equal(h.api.getPending().pendingToken,'');
});
test('late pending status cannot erase or overwrite a replacement identity',async()=>{
  let resolve;const h=authClient(()=>new Promise(r=>resolve=r));h.api.storePending({pendingToken:'old',openid:'a'});
  const pending=h.api.refreshPending();h.api.storePending({pendingToken:'new',openid:'b'});resolve({phoneVerified:true});
  await assert.rejects(pending,e=>e.code==='stale_session');assert.equal(h.api.getPending().pendingToken,'new');
});
test('phone refusal never adds an authorization dialog',()=>{const h=authClient(()=>{});h.api.handlePhoneAuthFailure({errMsg:'getPhoneNumber:fail user deny'});h.api.handlePhoneAuthFailure({errMsg:'getPhoneNumber:fail cancel'});assert.equal(h.calls.length,0);});
test('a late phone response cannot restore a logged-out member session',async()=>{
  let resolve;const h=authClient(()=>new Promise(r=>resolve=r));h.api.storePending({pendingToken:'old',openid:'a'});
  const pending=h.api.bindPhone('phone-code');h.api.clearPending();resolve({token:'member'});
  await assert.rejects(pending,e=>e.code==='stale_session');assert.equal(h.transport.getToken(),'');
});

function memberPage(){
  let definition;const modals=[],navigation=[],app={globalData:{state:null},login:async()=>({requiresPhone:true,profile:{phoneVerified:false}})};
  vm.runInNewContext(source('behaviors/member-ui.js'),{module:{exports:{}},Behavior:d=>definition=d,getApp:()=>app,wx:{showModal:o=>modals.push(o),navigateTo:o=>navigation.push(o.url),showToast:()=>{}},require:name=>{
    if(name.endsWith('/services/request'))return {request:()=>assert.fail('No membership request'),getToken:()=>''};
    if(name.endsWith('/services/auth'))return {getPending:()=>({profile:{}})};
    if(name.endsWith('/ui-model'))return require(path.join(root,'utils/ui-model'));
    if(name.endsWith('/identityStore'))return {readDrafts:()=>({})};
    if(name.endsWith('/errorMap'))return {toast:()=>{}};
    return {};
  }});
  const page={...definition.methods,data:{...definition.data},setData(p){Object.assign(this.data,p);}};
  return {page,modals,navigation,app};
}
test('anonymous and phone-unverified users cannot open plus even through the page handler',()=>{
  const h=memberPage();h.app.login=()=>assert.fail('Disabled plus must not start login');
  for(const status of [{requiresLogin:true},{requiresPhone:true,profile:{phoneVerified:false}},{requiresLogin:true,profile:{phoneVerified:true}}]){
    h.page.acceptLogin(status);h.page.openPlus();h.page.openPlus();
    assert.equal(h.page.data.uiPanel,'');assert.equal(h.modals.length,0);assert.equal(h.navigation.length,0);
  }
});

test('phone-verified pending identities including restricted members cannot open plus',()=>{
  const h=memberPage();h.app.login=()=>assert.fail('Disabled plus must not start login');
  for(const memberReason of ['not_registered','membership_restricted','phone_required','']){
    h.page.acceptLogin({requiresPhone:true,profile:{phoneVerified:true,memberReason}});h.page.openPlus();h.page.openPlus();
    assert.equal(h.page.data.loggedIn,true);assert.equal(h.page.data.phoneVerified,true);assert.equal(h.page.data.bound,false);
    assert.equal(h.page.data.uiPanel,'');assert.equal(h.modals.length,0);assert.equal(h.navigation.length,0);
  }
});
test('valid members retain the original plus menu and pending login stays on the current page',async()=>{
  const h=memberPage();h.page.acceptLogin({state:{profile:{userId:'member'}}});h.page.openPlus();assert.equal(h.page.data.uiPanel,'plus');assert.equal(h.modals.length,0);
  h.page.data.bound=false;h.page.data.loggedIn=false;await h.page.login();assert.equal(h.page.data.loggedIn,true);assert.equal(h.page.data.bound,false);assert.equal(h.navigation.length,0);assert.equal(h.modals.length,0);
});
test('unmatched phone status is not confused with missing WeChat login',()=>{
  const h=memberPage();h.page.acceptLogin({requiresPhone:true,profile:{phoneVerified:true,memberReason:'not_registered'}});
  assert.equal(h.page.data.loggedIn,true);assert.equal(h.page.data.phoneVerified,true);assert.equal(h.page.data.bound,false);assert.equal(h.page.data.memberReason,'not_registered');h.page.openPlus();assert.equal(h.modals.length,0);
});

function tabBar(page){
  let definition;const navigation=[];
  vm.runInNewContext(source('custom-tab-bar/index.js'),{Component:d=>definition=d,require:()=>({}),getCurrentPages:()=>[page],wx:{switchTab:o=>navigation.push(o.url)}});
  const bar={...definition.methods,data:{...definition.data,plusDisabled:definition.properties.plusDisabled.value},setData(p){Object.assign(this.data,p);}};
  return {bar,definition,navigation,tap:key=>bar.onTap({currentTarget:{dataset:{key}}})};
}

test('tab bar defaults to disabled, ignores plus taps and keeps other tabs usable',()=>{
  const h=tabBar({data:{},openPlus:()=>assert.fail('Disabled plus must not invoke the page')});
  assert.equal(h.bar.data.plusDisabled,true);h.tap('plus');h.tap('courses');assert.deepEqual(h.navigation,['/pages/courses/courses']);
  for(const data of [{},{loggedIn:true,phoneVerified:false},{loggedIn:false,phoneVerified:true},{loggedIn:true,phoneVerified:true,bound:false},{loggedIn:false,phoneVerified:true,bound:true}]){
    const page={data,openPlus:()=>assert.fail('Unverified plus must not invoke the page')},current=tabBar(page);
    current.definition.lifetimes.attached.call(current.bar);assert.equal(current.bar.data.plusDisabled,true);current.tap('plus');
  }
  assert.match(source('custom-tab-bar/index.wxml'),/disabled="\{\{item.key==='plus'&&plusDisabled\}\}"/);
  assert.match(source('custom-tab-bar/index.wxss'),/\.tab\.plus-disabled \.plus\{background:#b7bdc3;color:#fff;box-shadow:none\}/);
});

test('tab bar resynchronizes access on show, logout and pending status changes',()=>{
  const h=memberPage(),tab=tabBar(h.page);h.page.getTabBar=()=>tab.bar;
  h.page.acceptLogin({state:{profile:{userId:'member'}}});assert.equal(tab.bar.data.plusDisabled,false);tab.tap('plus');assert.equal(h.page.data.uiPanel,'plus');
  h.page.acceptLogin({requiresPhone:true,profile:{phoneVerified:false}});assert.equal(tab.bar.data.plusDisabled,true);tab.tap('plus');assert.equal(h.page.data.uiPanel,'');
  for(const memberReason of ['not_registered','membership_restricted']){
    h.page.acceptLogin({requiresPhone:true,profile:{phoneVerified:true,memberReason}});assert.equal(tab.bar.data.plusDisabled,true);tab.tap('plus');assert.equal(h.modals.length,0);
  }
  h.page.acceptLogin({requiresLogin:true});assert.equal(tab.bar.data.plusDisabled,true);
  h.page.data.loggedIn=true;h.page.data.phoneVerified=true;h.page.data.bound=true;tab.definition.pageLifetimes.show.call(tab.bar);assert.equal(tab.bar.data.plusDisabled,false);
});

test('course detail tab bar receives the same access state as the four main tabs',()=>{
  const h=memberPage(),tab=tabBar(h.page);h.page.selectComponent=id=>id==='#detail-tab-bar'?tab.bar:null;
  h.page.acceptLogin({state:{profile:{userId:'member'}}});assert.equal(tab.bar.data.plusDisabled,false);
  h.page.resetMemberView();assert.equal(tab.bar.data.plusDisabled,true);tab.tap('plus');assert.equal(h.modals.length,0);
});

function browser(list){
  let definition;vm.runInNewContext(source('components/public-browser/index.js'),{Component:d=>definition=d,require:name=>name.endsWith('/public-content')?{list}:{},wx:{navigateTo:()=>{}}});
  const page={...definition.methods,data:{...definition.data,mode:'course'},active:true,setData(p){Object.assign(this.data,p);}};
  return {page,definition};
}
function publicClient(request){
  const module={exports:{}};
  vm.runInNewContext(source('services/public-content.js'),{module,require:name=>name==='./request'?{request}:{currentBaseUrl:()=> 'https://example.test/api'}});
  return module.exports;
}
test('public lists show empty content instead of login errors without sending credentials',async()=>{
  for(const failure of [{status:401},{status:403},{code:401},{code:403},{code:'login_required'},{code:'forbidden'}]){
    const client=publicClient(async(url,options)=>{
      assert.equal(url,'/public/library');assert.equal(options.header.Authorization,'');
      throw Object.assign(new Error('请先登录后再操作。'),failure);
    });
    for(const mode of ['home','course','qa','all']){
      const h=browser(client.list);h.page.data.mode=mode;await h.page.reload();
      assert.equal(h.page.data.error,'');assert.equal(h.page.data.loading,false);assert.equal(h.page.data.items.length,0);
      if(mode==='home'){assert.equal(h.page.data.sections.length,2);assert.equal(h.page.data.sections.every(s=>s.items.length===0),true);}
      else{assert.equal(h.page.data.total,0);assert.equal(h.page.data.hasMore,false);}
    }
  }
});
test('unavailable public courses do not hide available QAs on the home page',async()=>{
  const client=publicClient(async(url,options)=>{
    if(options.data.type==='course')throw Object.assign(new Error('请先登录后再操作。'),{status:401});
    return {items:[{id:9,title:'Public QA',type:'qa'}],page:1,total:1,hasMore:false};
  });
  const h=browser(client.list);h.page.data.mode='home';await h.page.reload();
  assert.equal(h.page.data.error,'');assert.equal(h.page.data.sections[0].items.length,0);assert.equal(h.page.data.sections[1].items[0].id,9);
});
test('public lists retain network and server errors for retry instead of reporting empty content',async()=>{
  for(const failure of [{code:'network'},{status:500}]){
    const error=Object.assign(new Error('暂时无法加载'),failure),client=publicClient(async()=>{throw error;});
    await assert.rejects(client.list({type:'course'}),e=>e===error);
    const h=browser(client.list);await h.page.reload();assert.equal(h.page.data.error,'暂时无法加载');assert.equal(h.page.data.loading,false);
  }
});
test('public detail authorization errors are not converted into successful empty records',async()=>{
  const error=Object.assign(new Error('请先登录后再操作。'),{status:401});
  await assert.rejects(publicClient(async()=>{throw error;}).detail(9),e=>e===error);
});
test('home requests three independent public courses and QAs without member data',async()=>{
  const calls=[],h=browser(async o=>{calls.push(o);return {items:[{id:o.type,title:'Public'}]};});h.page.data.mode='home';await h.page.reload();
  assert.deepEqual(calls.map(c=>c.type),['course','qa']);assert.equal(calls.every(c=>c.size===3),true);assert.equal(h.page.data.sections.length,2);
});
test('public search, pagination and empty results use only public source',async()=>{
  const calls=[],h=browser(async o=>{calls.push(o);return {items:o.q?[]:[{id:o.page}],page:o.page,hasMore:!o.q&&o.page===1,total:o.q?0:2};});
  await h.page.reload();await h.page.more();assert.equal(h.page.data.items.length,2);
  h.page.queryInput({detail:{value:'missing'}});await h.page.search();assert.equal(h.page.data.items.length,0);assert.equal(h.page.data.hasMore,false);assert.equal(calls[2].q,'missing');
});
test('returning to a public page reloads publication state and hiding drops delayed content',async()=>{
  let resolve;const h=browser(()=>new Promise(r=>resolve=r));const task=h.page.reload();h.definition.pageLifetimes.hide.call(h.page);resolve({items:[{id:9}],page:1});await task;assert.equal(h.page.data.items.length,0);assert.equal(h.page.data.loading,false);
});

test('public read errors separate the explanation and retry control',()=>{
  for(const name of ['components/public-browser/index','pages/public-detail/public-detail']){
    assert.match(source(name+'.wxml'),/class="empty public-error" role="alert"/);
    assert.match(source(name+'.wxss'),/\.public-error\{[^}]*flex-direction:column;[^}]*gap:12px/);
    assert.match(source(name+'.wxss'),/\.public-error \.ui-button\{min-height:44px/);
  }
});
test('phone authorization is present only on the separate verification page',()=>{
  for(const name of ['index','courses','qa','mine','course-detail','profile'])assert.doesNotMatch(source('pages/'+name+'/'+name+'.wxml'),/open-type="getPhoneNumber"/);
  assert.match(source('pages/member-verify/member-verify.wxml'),/open-type="getPhoneNumber"/);
  assert.match(source('components/page-header/index.wxml'),/wx:if="\{\{memberTools\}\}"/);
  for(const name of ['index','courses','qa']){const text=source('pages/'+name+'/'+name+'.wxml');assert.match(text,/<public-browser/);assert.doesNotMatch(text,/微信登录|授权手机号并认领会员/);}
});

test('mine and member verification have no standalone privacy-guide entry',()=>{
  assert.doesNotMatch(source('pages/mine/mine.wxml'),/隐私指引|bindtap="openPrivacy"/);
  const verification=source('pages/member-verify/member-verify.wxml');
  assert.doesNotMatch(verification,/bindtap="openPrivacy"|>\s*隐私指引\s*<\/button>/);
  assert.match(verification,/wx:if="\{\{privacyRequired\}\}"[^>]*open-type="agreePrivacyAuthorization"[^>]*bindagreeprivacyauthorization="agreePrivacy"/);
  assert.match(verification,/wx:else[^>]*open-type="getPhoneNumber"/);
});

test('member images download with authentication and reject responses from an old identity',async()=>{
  const pending=[];let token='a';const module={exports:{}};
  vm.runInNewContext(source('services/member-image.js'),{module,require:name=>name==='./request'?{getToken:()=>token}:name.endsWith('/config/env')?{currentBaseUrl:()=> 'https://example.test/api'}:{mediaUrl:v=>v||''},wx:{downloadFile:o=>pending.push(o)}});
  const url='https://example.test/api/files/public/key',task=module.exports.load(url);assert.equal(pending[0].header.Authorization,'Bearer a');assert.equal(pending[0].url,'https://example.test/api/files/key');
  token='b';pending[0].success({statusCode:200,tempFilePath:'tmp://old'});await assert.rejects(task);
  const fresh=module.exports.load(url);pending[1].success({statusCode:200,tempFilePath:'tmp://new'});assert.equal(await fresh,'tmp://new');
  assert.equal(await module.exports.load('https://external.example/avatar.png'),'https://external.example/avatar.png');
});

function verificationPage(){
  let definition,pending={pendingToken:'p',profile:{}},loginCalls=0,phoneCalls=0;
  const navigation=[],toasts=[],privacy=[],app={globalData:{},login:async()=>{loginCalls++;return {requiresPhone:true};},invalidateRefresh:()=>{}};
  const auth={getPending:()=>pending,bindPhone:async()=>{phoneCalls++;return {state:{profile:{userId:'member'}}};},refreshPending:async()=>{}};
  vm.runInNewContext(source('pages/member-verify/member-verify.js'),{Page:d=>definition=d,getApp:()=>app,wx:{getPrivacySetting:o=>privacy.push(o),showToast:o=>toasts.push(o.title),navigateBack:()=>navigation.push('back'),switchTab:()=>navigation.push('mine')},require:name=>name.endsWith('/auth')?auth:name.endsWith('/identityStore')?{cacheState:()=>{}}:name.endsWith('/config/env')?{currentBaseUrl:()=> 'https://example.test/api'}:{}});
  const page={...definition,data:{...definition.data},setData(p){Object.assign(this.data,p);}};
  return {page,app,auth,navigation,toasts,privacy,setPending:p=>pending=p,counts:()=>({loginCalls,phoneCalls})};
}

test('verification retains native privacy consent without starting phone authorization',async()=>{
  const h=verificationPage();h.page.onShow();await tick();
  h.privacy[0].success({needAuthorization:true});assert.equal(h.page.data.privacyRequired,true);
  h.page.agreePrivacy();assert.equal(h.page.data.privacyRequired,false);assert.equal(h.counts().phoneCalls,0);assert.deepEqual(h.navigation,[]);
});

test('verification refusal stays on page, never submits phone or opens another modal',async()=>{
  const h=verificationPage();h.page.onShow();await tick();
  await h.page.getPhone({detail:{errMsg:'getPhoneNumber:fail user deny'}});
  await h.page.getPhone({detail:{errMsg:'getPhoneNumber:fail cancel'}});
  assert.equal(h.counts().phoneCalls,0);assert.equal(h.page.data.busy,false);assert.equal(h.page.data.message,'');assert.deepEqual(h.navigation,[]);
});

test('verification prevents duplicate submissions and returns only after successful membership',async()=>{
  const h=verificationPage();h.page.onShow();await tick();let resolve,calls=0;
  h.auth.bindPhone=()=>{calls++;return new Promise(r=>resolve=r);};
  const task=h.page.getPhone({detail:{code:'phone'}});await h.page.getPhone({detail:{code:'phone'}});assert.equal(calls,1);
  resolve({state:{profile:{userId:'member'}}});await task;assert.deepEqual(h.navigation,['back']);assert.equal(h.app.globalData.state.profile.userId,'member');
});

test('unmatched phone preserves logged-in public access and shows a nonmodal explanation',async()=>{
  const h=verificationPage();h.page.onShow();await tick();
  h.auth.bindPhone=async()=>{throw Object.assign(new Error('not matched'),{code:'not_registered'});};
  h.auth.refreshPending=async()=>h.setPending({pendingToken:'p',profile:{phoneVerified:true,memberReason:'not_registered'}});
  await h.page.getPhone({detail:{code:'phone'}});assert.equal(h.page.data.loggedIn,true);assert.equal(h.page.data.phoneVerified,true);assert.match(h.page.data.message,/未匹配会员名册/);assert.deepEqual(h.navigation,[]);
  const markup=source('pages/member-verify/member-verify.wxml');
  assert.match(markup,/wx:if="\{\{!message&&loggedIn&&reason==='membership_restricted'\}\}"/);
  assert.match(markup,/wx:elif="\{\{!message&&loggedIn&&phoneVerified\}\}"/);
});

test('hiding and reentering verification resets busy and rejects the old response and privacy callback',async()=>{
  const h=verificationPage();h.page.onShow();await tick();let resolve;
  h.auth.bindPhone=()=>new Promise(r=>resolve=r);const task=h.page.getPhone({detail:{code:'phone'}});assert.equal(h.page.data.busy,true);
  h.page.onHide();h.page.onShow();await tick();assert.equal(h.page.data.busy,false);
  h.privacy[0].success({needAuthorization:true});assert.equal(h.page.data.privacyRequired,false);
  resolve({state:{profile:{userId:'old'}}});await task;assert.deepEqual(h.navigation,[]);assert.equal(h.app.globalData.state,undefined);
});

test('stale login status cannot finish a later verification visit',async()=>{
  const h=verificationPage();let resolve;h.app.login=()=>new Promise(r=>resolve=r);h.page.onShow();const old=resolve;
  h.page.onHide();h.page.onShow();old({state:{profile:{userId:'old'}}});await tick();assert.deepEqual(h.navigation,[]);assert.equal(h.page.data.checking,true);
  resolve({requiresPhone:true});await tick();assert.equal(h.page.data.checking,false);
});

test('logout discards late member requests and file uploads even when a token value is reused',async()=>{
  const storage=new Map([['gcw_token','a']]),calls=[],uploads=[],module={exports:{}};
  vm.runInNewContext(source('services/request.js'),{module,require:()=>({currentBaseUrl:()=> 'https://example.test/api'}),wx:{getStorageSync:k=>storage.get(k),setStorageSync:(k,v)=>storage.set(k,v),removeStorageSync:k=>storage.delete(k),request:o=>calls.push(o),uploadFile:o=>uploads.push(o)}});
  const api=module.exports,request=api.request('/member/state'),upload=api.upload('/files/upload','tmp://file');
  api.invalidateSession();
  calls[0].success({statusCode:200,data:{code:200,data:{profile:{userId:'old'}}}});
  uploads[0].success({statusCode:200,data:JSON.stringify({code:200,data:{path:'old'}})});
  await assert.rejects(request,e=>e.code==='stale_session');await assert.rejects(upload,e=>e.code==='stale_session');
});

test('private archive image response is discarded when logout invalidates its cache',async()=>{
  const pending=[],module={exports:{}};let token='a';
  vm.runInNewContext(source('services/archive-image.js'),{module,require:name=>name==='./request'?{getToken:()=>token}:name.endsWith('/config/env')?{currentBaseUrl:()=> 'https://example.test/api'}:{mediaUrl:v=>v},wx:{downloadFile:o=>pending.push(o)}});
  const task=module.exports.loadArchiveImage('https://example.test/api/files/public/'+'a'.repeat(32));
  module.exports.invalidateArchiveImage();token='b';pending[0].success({statusCode:200,tempFilePath:'tmp://old'});await assert.rejects(task);
});
