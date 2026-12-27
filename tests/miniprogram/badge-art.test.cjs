const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const path=require('node:path');
const root=path.resolve(__dirname,'../../miniprogram');
const art=require(path.join(root,'utils/badge-art'));
test('badge resolver preserves packaged artwork and resolves server URLs',()=>{
  assert.equal(art.artwork({icon:'clip'}),'/assets/ui/badge-clip.png');
  assert.equal(art.artwork({icon:'home',hidden:true}),'/assets/ui/badge-home-hidden.png');
  assert.equal(art.artwork({artworkUrl:'/assets/ui/badge-clip.png'}),'/assets/ui/badge-clip.png');
  assert.match(art.artwork({artworkUrl:'/api/files/public/new-key'}),/^https:\/\/[^/]+\/api\/files\/public\/new-key$/);
  assert.equal(art.artwork({artworkUrl:'https://example.test/badge.png'}),'https://example.test/badge.png');
  assert.equal(art.fallback({icon:'../../invalid'}),'/assets/ui/badge-spark.png');
});
function component(name){let spec;vm.runInNewContext(fs.readFileSync(path.join(root,'components',name,'index.js'),'utf8'),{Component:value=>spec=value,require:id=>id.includes('badge-art')?art:id.includes('request')?{request:()=>Promise.resolve({})}:{toast(){}},setTimeout,clearTimeout});return spec;}
test('collection, detail and hidden award share artwork and refresh selected image',()=>{
  const spec=component('growth-center'),instance={data:{...spec.data,state:{}},setData(value){Object.assign(this.data,value);},triggerEvent(){}};
  const state={badgeCatalog:[{key:'first',name:'第一步',icon:'clip',artworkUrl:'https://example.test/one.png'},{key:'restart',name:'再次出发',icon:'home',hidden:true}],game:{badges:['first']}};
  spec.observers['show,state'].call(instance,true,state);assert.equal(instance.data.badges.length,1);assert.equal(instance.data.badges[0].art,'https://example.test/one.png');
  spec.methods.detail.call(instance,{currentTarget:{dataset:{badge:instance.data.badges[0]}}});state.badgeCatalog[0].artworkUrl='https://example.test/two.png';spec.observers['show,state'].call(instance,true,state);assert.equal(instance.data.selected.art,'https://example.test/two.png');
  spec.methods.imageError.call(instance,{currentTarget:{dataset:{key:'first'}}});assert.equal(instance.data['selected.art'],'/assets/ui/badge-clip.png');
});
test('reward artwork refreshes without changing earned keys or reward sequence',()=>{
  const spec=component('reward-layer'),instance={...spec.methods,data:{...spec.data,state:{badgeCatalog:[{key:'warm',name:'微光使者',icon:'heart',hidden:true,artworkUrl:'https://example.test/warm.png'}]},badgeIds:['warm'],boxKeys:[]},setData(value){Object.assign(this.data,value);},triggerEvent(){}};
  spec.methods.next.call(instance);assert.equal(instance.data.badge.key,'warm');assert.equal(instance.data.badge.art,'https://example.test/warm.png');assert.equal(instance.data.stage,'award');
  spec.methods.imageError.call(instance);assert.equal(instance.data['badge.art'],'/assets/ui/badge-heart-hidden.png');
});
test('image boxes retain dimensions and use aspectFit in every badge entrypoint',()=>{
  const css=fs.readFileSync(path.join(root,'styles/base.wxss'),'utf8');assert.match(css,/\.medal-art\{[^}]*width:76px;height:83\.6px/);assert.match(css,/\.award-art\{[^}]*width:140px;height:154px/);
  for(const name of ['growth-center','reward-layer']){const template=fs.readFileSync(path.join(root,'components',name,'index.wxml'),'utf8');for(const tag of template.match(/<image[^>]*class="(?:medal-art|award-art)"[^>]*\/>/g)||[]){assert.match(tag,/mode="aspectFit"/);assert.match(tag,/binderror="imageError"/);}}
});
