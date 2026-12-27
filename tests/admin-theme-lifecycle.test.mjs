import test from 'node:test';
import assert from 'node:assert/strict';
import {publishThemeVersion,activateThemeVersion,activeThemeFirst} from '../admin-web/src/theme-lifecycle.mjs';

test('current theme stays first without changing the remaining order or source list',()=>{
  const themes=[{id:'new-draft'},{id:'old'},{id:'current'},{id:'builtin'}];
  assert.deepEqual(activeThemeFirst(themes,'current').map(t=>t.id),['current','new-draft','old','builtin']);
  assert.equal(themes[0].id,'new-draft');
  assert.deepEqual(activeThemeFirst(themes,'missing'),themes);
});

function fixture(responses = {}) {
  const calls = [];
  const api = Object.fromEntries(['get','post'].map(method => [method, async (url, body) => {
    calls.push({method,url,body});
    const value = responses[url];
    if (value instanceof Error) throw value;
    return value || {};
  }]));
  return {api,calls};
}

for (const [scope,base] of [['appearance','/admin/appearance/themes'],['badges','/admin/badge-themes']]) {
  const theme = {id:'example',revision:3,status:'published'};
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
