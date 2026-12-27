import test from 'node:test';
import assert from 'node:assert/strict';
import {publishThemeVersion,activateThemeVersion,activeThemeFirst,themeDeleteReason,deleteThemeVersion} from '../admin-web/src/theme-lifecycle.mjs';

test('current theme stays first without changing the remaining order or source list',()=>{
  const themes=[{id:'new-draft'},{id:'old'},{id:'current'},{id:'builtin'}];
  assert.deepEqual(activeThemeFirst(themes,'current').map(t=>t.id),['current','new-draft','old','builtin']);
  assert.equal(themes[0].id,'new-draft');
  assert.deepEqual(activeThemeFirst(themes,'missing'),themes);
});

function fixture(responses = {}) {
  const calls = [];
  const api = Object.fromEntries(['get','post','delete'].map(method => [method, async (url, body) => {
    calls.push({method,url,body});
    const value = responses[url];
    if (value instanceof Error) throw value;
    return value || {};
  }]));
  return {api,calls};
}

for (const [scope,base] of [['appearance','/admin/appearance/themes'],['badges','/admin/badge-themes']]) {
  const theme = {id:'example',revision:3,status:'published'};
  test(scope + ' deletion asks for confirmation and includes the version',async()=>{
    const {api,calls}=fixture();let prompt='';
    assert.equal(await deleteThemeVersion(api,scope,{...theme,name:'试用主题'},{themeId:'other'},text=>{prompt=text;return true;}),true);
    assert.match(prompt,/试用主题/);assert.match(prompt,/无法恢复/);
    assert.deepEqual(calls,[{method:'delete',url:base+'/example',body:{params:{revision:3}}}]);
  });
  test(scope + ' cancel and protected themes never send a delete request',async()=>{
    const {api,calls}=fixture();
    assert.equal(await deleteThemeVersion(api,scope,theme,{},()=>false),false);
    await assert.rejects(deleteThemeVersion(api,scope,theme,{themeId:'example'},()=>assert.fail('must not confirm')),/当前启用/);
    const builtins=scope==='appearance'?['forest-original-v1','orange-light-v1.3']:['builtin'];
    for(const id of builtins){assert.match(themeDeleteReason(scope,{id},{}),/内置/);await assert.rejects(deleteThemeVersion(api,scope,{...theme,id},{},()=>true),/内置/);}
    assert.equal(calls.length,0);
  });
  test(scope + ' failed deletion propagates without retry or activation',async()=>{
    const {api,calls}=fixture({[base+'/example']:new Error('版本冲突')});
    await assert.rejects(deleteThemeVersion(api,scope,theme,{},()=>true),/版本冲突/);
    assert.equal(calls.length,1);
  });
  test(scope + ' publishing does not preview or activate', async () => {
    const {api,calls} = fixture();
    await publishThemeVersion(api,scope,{...theme,status:'draft'});
    assert.deepEqual(calls,[{method:'post',url:base+'/example/publish',body:{revision:3}}]);
  });
  test(scope + ' list activation validates the same version before switching', async () => {
    const preview = {previewRevision:3,previewHash:'saved-content',previewCatalogHash:'catalog',missing:[]};
    const {api,calls} = fixture({[base+'/example/preview']:preview});
    await activateThemeVersion(api,scope,theme,{version:7});
    assert.equal(calls.length,2);
    assert.deepEqual(calls[0],{method:scope==='appearance'?'post':'get',url:base+'/example/preview',body:scope==='appearance'?{revision:3}:{params:{revision:3}}});
    assert.deepEqual(calls[1],{method:'post',url:base+'/example/activate',body:scope==='appearance'?{revision:3,previewHash:'saved-content',activeVersion:7}:{revision:3,previewCatalogHash:'catalog'}});
  });
  test(scope + ' never auto-publishes drafts on activation', async () => {
    const {api,calls} = fixture();
    await assert.rejects(activateThemeVersion(api,scope,{...theme,status:'draft'},{}),/请先发布/);
    assert.equal(calls.length,0);
  });
  test(scope + ' preview failure leaves the active version untouched', async () => {
    const {api,calls} = fixture({[base+'/example/preview']:new Error('version conflict')});
    await assert.rejects(activateThemeVersion(api,scope,theme,{}),/version conflict/);
    assert.equal(calls.length,1);
  });
  test(scope + ' failed activation is reported without retrying or publishing', async () => {
    const {api,calls} = fixture({[base+'/example/preview']:{previewRevision:3},[base+'/example/activate']:new Error('save failed')});
    await assert.rejects(activateThemeVersion(api,scope,theme,{}),/save failed/);
    assert.equal(calls.length,2);
  });
}
test('missing badge artwork prevents switching',async()=>{
  const {api,calls} = fixture({'/admin/badge-themes/example/preview':{missing:['第一步']}});
  await assert.rejects(activateThemeVersion(api,'badges',{id:'example',status:'published'},{}),/第一步/);
  assert.equal(calls.length,1);
});
