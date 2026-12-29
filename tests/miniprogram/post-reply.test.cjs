const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const root=path.resolve(__dirname,'../../miniprogram');

function card(options={}){
  let definition;const events=[],callbacks=[];
  vm.runInNewContext(fs.readFileSync(path.join(root,'components/post-card/index.js'),'utf8'),{
    Component(value){definition=value;},
    require(name){return name.endsWith('/date')?{isLong:body=>String(body||'').length>140}:name.endsWith('/page')?{mediaUrl:(value,url)=>url||value||''}:name.endsWith('/member-image')?{protectedUrl:()=>''}:{};}
  });
  const instance={...definition.methods,data:{...definition.data,post:{id:7},draft:''},setData(patch,done){Object.assign(this.data,patch);if(done){if(options.defer)callbacks.push(()=>done.call(this));else done.call(this);}},triggerEvent(name,value){events.push({name,...value});}};
  function update(patch={}){Object.assign(instance.data,patch);const d=instance.data;definition.observers['post,selfId,displayName,courses,draft'].call(instance,d.post,d.selfId||'member',d.displayName||'本人',d.courses||[],d.draft);}
  update();
  definition.observers.reset.call(instance,0);
  return {instance,events,definition,callbacks,update};
}
const replyEvent=name=>({currentTarget:{dataset:name?{item:{name}}:{}}});

test('reply editor is absent by default and opens only after an explicit reply action',()=>{
  const h=card();assert.equal(h.instance.data.replyOpen,false);
  h.instance.focusReply(replyEvent());assert.equal(h.instance.data.replyOpen,true);assert.equal(h.instance.data.replyFocus,true);
  const markup=fs.readFileSync(path.join(root,'components/post-card/index.wxml'),'utf8');
  assert.match(markup,/wx:if="{{!post.private&&replyOpen}}" class="reply-editor"/);
});

test('collapse and blur keep typed text and selected recipient, cancel target keeps text',()=>{
  const h=card();h.instance.focusReply(replyEvent('伙伴'));h.instance.inputReply({detail:{value:'一起加油'}});
  h.instance.blurReply();assert.equal(h.instance.data.replyOpen,true);assert.equal(h.instance.data.replyFocus,false);
  h.instance.closeReply();assert.equal(h.instance.data.replyDraft,'一起加油');assert.equal(h.instance.data.toName,'伙伴');
  h.instance.focusReply(replyEvent());assert.equal(h.instance.data.toName,'伙伴');
  h.instance.clearReplyTarget();assert.equal(h.instance.data.toName,'');assert.equal(h.instance.data.replyDraft,'一起加油');
  assert.deepEqual({...h.events.at(-1)},{name:'replydraft',postId:7,body:'一起加油',toName:''});
});

test('draft restores both legacy text and recipient without opening or clobbering live typing on refresh',()=>{
  const h=card();h.update({draft:'旧草稿'});assert.equal(h.instance.data.replyDraft,'旧草稿');
  h.update({draft:{body:'新草稿',toName:'伙伴'}});assert.equal(h.instance.data.toName,'伙伴');assert.equal(h.instance.data.replyOpen,false);
  h.instance.focusReply(replyEvent());h.instance.inputReply({detail:{value:'正在编辑'}});
  h.update({post:{id:7,likes:2}});assert.equal(h.instance.data.replyDraft,'正在编辑');assert.equal(h.instance.data.replyOpen,true);
});

test('successful submit reset clears editor, while failed submission leaves it open and unchanged',()=>{
  const h=card();h.instance.focusReply(replyEvent('伙伴'));h.instance.inputReply({detail:{value:'保留文字'}});
  h.instance.emit({currentTarget:{dataset:{action:'send-reply'}}});
  assert.equal(h.instance.data.replyOpen,true);assert.equal(h.instance.data.replyDraft,'保留文字');
  assert.equal(h.events.at(-1).body,'保留文字');assert.equal(h.events.at(-1).toName,'伙伴');
  h.definition.observers.reset.call(h.instance,1);
  assert.equal(h.instance.data.replyOpen,false);assert.equal(h.instance.data.replyDraft,'');assert.equal(h.instance.data.toName,'');
});

test('reset observer uses the single value supplied by WeChat and ignores repeated counters',()=>{
  const h=card();h.instance.focusReply(replyEvent());h.instance.inputReply({detail:{value:'第一次'}});
  h.definition.observers.reset.call(h.instance,1);
  assert.equal(h.instance.data.replyOpen,false);assert.equal(h.instance.data.replyDraft,'');
  h.instance.focusReply(replyEvent());h.instance.inputReply({detail:{value:'第二次'}});
  h.definition.observers.reset.call(h.instance,1);
  assert.equal(h.instance.data.replyOpen,true);assert.equal(h.instance.data.replyDraft,'第二次');
});

test('page hiding or detaching invalidates deferred focus without discarding draft',()=>{
  for(const event of ['hide','detached']){
    const h=card({defer:true});h.instance.focusReply(replyEvent());h.instance.inputReply({detail:{value:'保留草稿'}});
    (event==='hide'?h.definition.pageLifetimes.hide:h.definition.lifetimes.detached).call(h.instance);
    h.callbacks.forEach(fn=>fn());assert.equal(h.instance.data.replyFocus,false);assert.equal(h.instance.data.replyDraft,'保留草稿');
    if(event==='hide')assert.equal(h.instance.data.replyOpen,false);
  }
});

test('different accounts and posts have independent drafts and private records cannot open replies',()=>{
  const a=card(),b=card();a.instance.focusReply(replyEvent('伙伴'));a.instance.inputReply({detail:{value:'A的草稿'}});
  assert.equal(b.instance.data.replyDraft,'');assert.equal(b.instance.data.replyOpen,false);
  a.update({selfId:'other',draft:'A的旧属性草稿'});assert.equal(a.instance.data.replyOpen,false);assert.equal(a.instance.data.toName,'');assert.equal(a.instance.data.replyDraft,'');
  a.instance.inputReply({detail:{value:'旧输入框延迟事件'}});assert.equal(a.instance.data.replyDraft,'');
  a.update({draft:'另一账号草稿'});assert.equal(a.instance.data.replyDraft,'另一账号草稿');
  a.update({post:{id:8,private:true},draft:''});a.instance.focusReply(replyEvent());assert.equal(a.instance.data.replyOpen,false);assert.equal(a.instance.data.replyDraft,'');
});

function pageHarness(fail=false){
  let definition;const drafts={},requests=[],toasts=[];
  vm.runInNewContext(fs.readFileSync(path.join(root,'behaviors/member-ui.js'),'utf8'),{
    module:{exports:{}},
    Behavior(value){definition=value;},
    require(name){
      if(name.endsWith('/request'))return {request:(url,options)=>{requests.push({url,...options});return fail?Promise.reject(new Error('offline')):Promise.resolve({points:0});}};
      if(name.endsWith('/errorMap'))return {toast:message=>toasts.push(message)};
      if(name.endsWith('/identityStore'))return {writeDraft:(k,v)=>drafts[k]=v,clearDraft:k=>delete drafts[k],readDrafts:()=>({...drafts})};
      return {};
    }
  });
  const page={...definition.methods,data:{replyReset:{}},setData(patch){Object.assign(this.data,patch);},showReward(){},refresh(){return Promise.resolve();}};
  return {page,drafts,requests,toasts};
}

test('shared page saves structured draft and clears it only after API success',async()=>{
  for(const fail of [false,true]){
    const h=pageHarness(fail);h.page.saveReplyDraft({detail:{postId:7,body:'你好',toName:'伙伴'}});
    h.page.postAction({detail:{action:'send-reply',post:{id:7},body:'你好',toName:'伙伴'}});
    await new Promise(r=>setImmediate(r));
    assert.equal(h.requests[0].data.toName,'伙伴');
    assert.equal(h.drafts['reply:7']!==undefined,fail);
    assert.equal(h.page.data.replyReset[7],fail?undefined:1);
    assert.equal(h.toasts.length,fail?1:0);
  }
});

test('empty reply keeps the draft and never sends a request',()=>{
  const h=pageHarness();h.page.postAction({detail:{action:'send-reply',post:{id:7},body:'  '}});assert.equal(h.requests.length,0);assert.equal(h.toasts.length,1);
});
