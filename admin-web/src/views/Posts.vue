<template>
  <div class="card"><div class="row">
    <input v-model="search" class="grow" placeholder="搜索会员、标题或内容（服务端检索）" @change="load(1)"/>
    <select v-model="scope" v-original-scope="scope" style="width:auto;min-width:140px" @change="load(1)"><option v-for="(item,index) in scopeOptions" :key="index" :value="item">{{item}}</option></select>
    <button v-if="!work&&can('publish_team_post')" class="primary" @click="openTeam"><Plus :size="16"/>发布团队动态</button>
  </div></div>
  <div class="card row between"><small>共 {{total}} 条记录 · 第 {{page}}/{{pages}} 页{{total>0?'（服务端分页，可检索全部历史记录）':''}}</small><div class="row"><button @click="load(page-1)">上一页</button><button @click="load(page+1)">下一页</button></div></div>
  <div v-for="p in items" :key="p.id" class="card">
    <div class="row between"><div><b>{{p.name}}</b> · <small>{{p.tag}} · {{p.private?'私人作业':'会员可见'}}{{p.pinned?' · 已置顶':''}}</small></div><span class="tag">{{p.hidden?'已隐藏':p.featured?'精选':p.feedback?'已点评':'普通'}}</span></div>
    <h2 style="margin-top:10px">{{p.title}}</h2><PostBody :html="p.kind==='official'?p.bodyHtml:''" :text="p.body"/>
    <small>{{p.likes}} 次鼓励 · {{(p.replies||[]).length}} 条回应</small>
    <p v-for="(r,i) in p.replies" :key="i" class="text reply-preview"><b>{{r.name}}：</b>{{r.text}}</p>
    <p v-if="p.feedback" class="text feedback-preview"><b>团队点评 · {{p.feedbackName||'成长会团队'}}{{p.feedbackAt?' · '+String(p.feedbackAt).slice(0,16).replace('T',' '):''}}：</b>{{p.feedback}}</p>
    <div class="row" style="margin-top:14px">
      <button v-if="can('comment_assignment')" class="primary" @click="feedback(p)">{{p.feedback?'编辑点评':'团队反馈'}}</button>
      <button v-if="can('feature_post')&&!p.private" @click="patch(p,{featured:!p.featured})">{{p.featured?'取消精选':'设为精选'}}</button>
      <button v-if="can('pin_post')&&!p.private" @click="patch(p,{pinned:!p.pinned})">{{p.pinned?'取消置顶':'设置置顶'}}</button>
      <button v-if="can('moderate_post')" @click="edit(p)">编辑动态</button>
      <button v-if="can('moderate_post')&&!p.private" @click="patch(p,{hidden:!p.hidden})">{{p.hidden?'恢复显示':'隐藏动态'}}</button>
    </div>
  </div>
  <div v-if="feedbackFor" class="drawer-mask" @click.self="feedbackFor=null"><div class="drawer">
    <div class="row between"><h2>{{feedbackFor.feedback?'编辑团队点评':'成长会团队反馈'}}</h2><button @click="feedbackFor=null">关闭</button></div>
    <p v-if="feedbackFor.feedback" class="muted">已有点评：{{feedbackFor.feedbackName||'成长会团队'}} · {{String(feedbackFor.feedbackAt||'').slice(0,16).replace('T',' ')}}。保存会覆盖原点评，学员会收到一条新通知。</p>
    <p v-else class="muted">点评会以你的真实姓名署名，学员在学习单元内可见。</p>
    <label>反馈内容</label><textarea v-model="feedbackBody" rows="6"></textarea><button class="primary" @click="sendFeedback">{{feedbackFor.feedback?'保存修改':'发送反馈'}}</button>
  </div></div>
  <div v-if="editRow" class="drawer-mask" @click.self="closeEdit"><div class="drawer" :class="{'note-drawer':editRow.kind==='official'}">
    <div class="row between"><h2>{{editRow.kind==='official'?'编辑强哥思考笔记':'编辑社区动态'}}</h2><button :disabled="saving||editorBusy" @click="closeEdit">关闭</button></div>
    <label for="edit-title">标题</label><input id="edit-title" v-model="editRow.title" maxlength="200"/>
    <label>正文</label>
    <PostEditor v-if="editRow.kind==='official'" v-model="editRow.bodyHtml" :plain-text="editRow.body" :disabled="saving" @text="editRow.body=$event" @busy="editorBusy=$event"/>
    <textarea v-else v-model="editRow.body"></textarea>
    <label>标签（仅可选用后台启用的标签）</label><select v-model="editRow.tag"><option v-for="t in categories" :key="t">{{t}}</option></select>
    <label v-if="editRow.private">可见范围</label><select v-if="editRow.private" v-model="editRow.visibility"><option value="public">会员可见</option><option value="private">仅本人与员工</option></select>
    <p v-if="formError" class="notice" role="alert">{{formError}}</p>
    <div class="note-actions"><button class="primary" :disabled="saving||editorBusy" @click="saveEdit"><Save :size="16"/>{{saving?'保存中…':'保存'}}</button></div>
  </div></div>
  <div v-if="teamOpen" class="drawer-mask" @click.self="closeTeam"><div class="drawer note-drawer">
    <div class="row between"><h2>发布团队动态</h2><button :disabled="saving||editorBusy" @click="closeTeam">关闭</button></div>
    <label for="team-title">标题</label><input id="team-title" v-model="team.title" maxlength="200"/>
    <label>正文</label><PostEditor v-model="team.bodyHtml" :plain-text="team.body" :disabled="saving" @text="team.body=$event" @busy="editorBusy=$event"/>
    <p v-if="formError" class="notice" role="alert">{{formError}}</p>
    <div class="note-actions"><button class="primary" :disabled="saving||editorBusy" @click="publishTeam"><Send :size="16"/>{{saving?'发布中…':'发布'}}</button></div>
  </div></div>
</template>
<script setup>
import {ref,onMounted,computed,watch} from 'vue';import {useRoute} from 'vue-router';import {Plus,Save,Send} from '@lucide/vue';
import api from '../api';import PostEditor from '../components/PostEditor.vue';import PostBody from '../components/PostBody.vue';
const props=defineProps({state:{type:Object,default:()=>({})},viewYear:Number}),emit=defineEmits(['refresh']);
const route=useRoute(),work=computed(()=>route.path==='/posts');
const blank=()=>({title:'',body:'',bodyHtml:'',pinned:false});
const items=ref([]),total=ref(0),page=ref(1),pages=ref(1),search=ref(''),scope=ref(route.query.scope||'全部'),feedbackFor=ref(null),feedbackBody=ref(''),editRow=ref(null),teamOpen=ref(false),team=ref(blank()),saving=ref(false),editorBusy=ref(false),formError=ref('');
const categories=computed(()=>{const tags=props.state?.enums?.tags,options=Array.isArray(tags)&&tags.length?tags.filter(t=>t.enabled).map(t=>t.label):(props.state?.enums?.categories||['全部','我要报喜','作业打卡','年度目标','周复盘','精选']).slice();const current=editRow.value?.tag;if(current&&!options.includes(current))options.unshift(current);return options;});
const scopeOptions=computed(()=>(work.value?['全部','待反馈','精选']:['全部','精选','已隐藏']).concat((props.state?.enums?.categories||['全部']).filter(item=>item!=='全部')));
function syncOriginalScope(el,binding){let selected=-1;Array.from(el.options).forEach((option,index)=>{const match=option.value===binding.value;option.defaultSelected=match;if(match)selected=index;});if(selected>=0)el.selectedIndex=selected;}
const vOriginalScope={mounted:syncOriginalScope,updated:syncOriginalScope};
function can(k){return props.state?.role==='admin'||!!(props.state?.enums?.permissions?.mine?.[k]);}
async function load(p){if(p<1)return;page.value=p;try{const r=await api.get('/admin/posts',{params:{page:p,size:30,kind:work.value?'assignment':undefined,year:props.viewYear,search:search.value||undefined,scope:scope.value==='全部'?undefined:scope.value}});items.value=(r.items||[]).filter(p=>work.value?p.kind==='assignment':!p.private);total.value=r.total||0;pages.value=r.pages||1;}catch(e){alert(e.message);}}
function feedback(p){feedbackFor.value=p;feedbackBody.value=p.feedback||'';}
async function sendFeedback(){try{await api.post('/admin/posts/'+feedbackFor.value.id+'/feedback',{body:feedbackBody.value});feedbackFor.value=null;await load(page.value);}catch(e){alert(e.message);}}
async function patch(p,patch){try{await api.post('/admin/posts/'+p.id,{patch:patch});await load(page.value);}catch(e){alert(e.message);}}
function edit(p){formError.value='';editorBusy.value=false;editRow.value={...p};}
function closeEdit(){if(!saving.value&&!editorBusy.value)editRow.value=null;}
function openTeam(){formError.value='';editorBusy.value=false;teamOpen.value=true;}
function closeTeam(){if(!saving.value&&!editorBusy.value)teamOpen.value=false;}
function validateNote(note){if(!note.title?.trim())throw Error('请填写标题');if(!note.body?.trim()&&!note.bodyHtml?.includes('<img '))throw Error('请填写正文或插入图片');}
async function saveEdit(){
  if(saving.value||editorBusy.value)return;formError.value='';
  try{
    if(editRow.value.kind==='official')validateNote(editRow.value);
    saving.value=true;const p=editRow.value;
    await api.post('/admin/posts/'+p.id,{patch:{tag:p.tag,title:p.title,body:p.body,visibility:p.visibility,...(p.kind==='official'?{bodyHtml:p.bodyHtml}:{})}});
    editRow.value=null;await load(page.value);
  }catch(e){formError.value=e.message;}finally{saving.value=false;}
}
async function publishTeam(){
  if(saving.value||editorBusy.value)return;formError.value='';
  try{validateNote(team.value);saving.value=true;await api.post('/admin/team-posts',team.value);teamOpen.value=false;team.value=blank();await load(1);emit('refresh');}
  catch(e){formError.value=e.message;}finally{saving.value=false;}
}
watch(()=>props.viewYear,()=>load(1));defineExpose({refreshData:()=>load(page.value)});onMounted(()=>load(1));
</script>
<style scoped>
.note-drawer{width:min(780px,100%)}.note-actions{display:flex;justify-content:flex-end;margin-top:20px;padding-bottom:8px}.reply-preview{margin-top:8px;background:var(--gcw-legacy-f1f5ed,#f1f5ed);padding:8px}.feedback-preview{margin-top:8px;background:var(--gcw-legacy-e7eddf,#e7eddf);padding:8px}
</style>
