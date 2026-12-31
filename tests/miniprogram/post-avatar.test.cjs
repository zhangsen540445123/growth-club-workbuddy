const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');

function card(){
  let definition;
  vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../../miniprogram/components/post-card/index.js'),'utf8'),{
    Component(value){definition=value;},
    require(name){
      if(name.endsWith('/date'))return {isLong:value=>String(value||'').length>140};
      if(name.endsWith('/page'))return {mediaUrl:(value,url)=>url||value||''};
      if(name.endsWith('/member-image'))return {protectedUrl:()=>''};
      return {};
    }
  });
  const instance={data:{...definition.data},setData(value){Object.assign(this.data,value);}};
  return {instance,update(post,selfId='self',name='本人昵称'){definition.observers['post,selfId,displayName,courses,draft'].call(instance,post,selfId,name,[],'');}};
}

test('own historical post uses the author avatar and current display name',()=>{
  const {instance,update}=card();
  update({name:'我',owner:'self',ownerAvatar:'avatar-path',ownerAvatarUrl:'https://files.example/self.png'});
  assert.equal(instance.data.avatar,'https://files.example/self.png');
  assert.equal(instance.data.avatarText,'称');
  assert.equal(instance.data.author,'本人昵称');
});

test('other members keep their own avatar instead of inheriting the viewer avatar',()=>{
  const {instance,update}=card();
  update({name:'伙伴小王',owner:'other',ownerAvatarUrl:'https://files.example/other.png'});
  assert.equal(instance.data.avatar,'https://files.example/other.png');
  assert.equal(instance.data.avatarText,'王');
  assert.equal(instance.data.canEdit,false);
});

test('refresh replaces the avatar on the same existing post and clears removed avatars',()=>{
  const {instance,update}=card(),post={id:15,name:'伙伴',ownerAvatar:'first-path'};
  update(post);assert.equal(instance.data.avatar,'first-path');
  update({...post,ownerAvatar:'second-path',ownerAvatarUrl:'https://files.example/second.png'});
  assert.equal(instance.data.avatar,'https://files.example/second.png');
  update({...post,ownerAvatar:null,ownerAvatarUrl:null});assert.equal(instance.data.avatar,'');
});

test('old responses without avatar fields still produce a readable initial',()=>{
  const {instance,update}=card();
  update({name:'老会员',body:'历史动态'});
  assert.equal(instance.data.avatar,'');assert.equal(instance.data.avatarText,'员');
});

test('historical assignment keeps its deleted course title',()=>{
  const {instance,update}=card();
  update({id:18,kind:'assignment',task:44,courseDeleted:true,courseTitle:'原课程名称'});
  assert.equal(instance.data.courseTitle,'原课程名称');
  const template=fs.readFileSync(path.join(__dirname,'../../miniprogram/components/post-card/index.wxml'),'utf8');
  assert.match(template,/wx:if="{{post\.courseDeleted}}"/);
  assert.match(template,/课程已删除/);
});

test('shared avatar falls back on image errors and retries when its URL changes',()=>{
  let definition;
  vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../../miniprogram/components/member-avatar/index.js'),'utf8'),{Component(value){definition=value;},require(name){return name.endsWith('/member-image')?{protectedUrl:()=>''}:{};}});
  const instance={data:{failed:false},setData(value){Object.assign(this.data,value);}};
  definition.methods.error.call(instance);assert.equal(instance.data.failed,true);
  definition.observers.src.call(instance,'https://files.example/new.png');assert.equal(instance.data.failed,false);
});
