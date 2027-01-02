const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),vm=require('node:vm');
const root=path.resolve(__dirname,'../../miniprogram');
function fixture(load){
  let definition;vm.runInNewContext(fs.readFileSync(path.join(root,'components/post-rich-body/index.js'),'utf8'),{Component:d=>definition=d,require:name=>name.endsWith('/member-image')?{load}:{}});
  const component={...definition.methods,data:{...definition.data,nodes:[]},setData(value){Object.assign(this.data,value);}};
  return {component,definition};
}
test('rich posts retain heading, bold and bullet nodes while resolving authenticated images',async()=>{
  const calls=[],h=fixture(async src=>{calls.push(src);return 'wxfile://authenticated.png';});
  h.component.data.nodes=[{type:'node',name:'h1',attrs:{style:'font-size:24px'},children:[{type:'text',text:'标题'}]},{type:'node',name:'ul',children:[{type:'node',name:'li',children:[{type:'node',name:'strong',children:[{type:'text',text:'重点'}]}]}]},{type:'node',name:'img',attrs:{src:'/api/files/public/key',style:'max-width:100%'}}];
  await h.component.render();assert.equal(calls.length,1);assert.equal(h.component.data.renderNodes[0].name,'h1');assert.equal(h.component.data.renderNodes[1].children[0].children[0].name,'strong');assert.equal(h.component.data.renderNodes[2].attrs.src,'wxfile://authenticated.png');assert.equal(h.component.data.nodes[2].attrs.src,'/api/files/public/key');
});
test('failed images leave readable content without exposing unauthenticated image URLs',async()=>{
  const h=fixture(async()=>{throw Error('failed');});h.component.data.nodes=[{type:'text',text:'正文'},{type:'node',name:'img',attrs:{src:'/api/files/public/key'}}];await h.component.render();assert.equal(h.component.data.renderNodes[0].text,'正文');assert.equal(h.component.data.renderNodes[1].type,'text');assert.match(h.component.data.renderNodes[1].text,/配图/);
});
test('hidden pages and superseded posts cannot receive late images',async()=>{
  for(const hide of [true,false]){
    let resolve;const h=fixture(()=>new Promise(r=>resolve=r));h.component.data.nodes=[{type:'node',name:'img',attrs:{src:'/api/files/public/key'}}];const task=h.component.render();
    if(hide)h.definition.pageLifetimes.hide.call(h.component);else{h.component.data.nodes=[{type:'text',text:'新账号内容'}];await h.component.render();}
    resolve('wxfile://old.png');await task;assert.equal(h.component.data.renderNodes.length,hide?0:1);if(!hide)assert.equal(h.component.data.renderNodes[0].text,'新账号内容');
  }
});
test('note text is visible immediately while protected pictures are still loading',async()=>{
  let resolve;const h=fixture(()=>new Promise(r=>resolve=r));h.component.data.nodes=[{type:'text',text:'立即显示的正文'},{type:'node',name:'img',attrs:{src:'/api/files/public/key'}}];
  const task=h.component.render();assert.equal(h.component.data.renderNodes[0].text,'立即显示的正文');assert.equal(h.component.data.renderNodes[1].type,'text');resolve('wxfile://ready.png');await task;assert.equal(h.component.data.renderNodes[1].attrs.src,'wxfile://ready.png');
});
test('post cards retain plain text folding and use rich nodes only for expanded rich posts',()=>{
  const markup=fs.readFileSync(path.join(root,'components/post-card/index.wxml'),'utf8');assert.match(markup,/post.bodyNodes.length&&\(!long\|\|expanded\)/);assert.match(markup,/<text wx:else class="post-body/);assert.match(markup,/owner-key="{{selfId}}"/);
});
