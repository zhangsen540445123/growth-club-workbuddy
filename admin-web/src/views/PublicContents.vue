<template>
  <section class="public-contents">
    <div class="public-toolbar">
      <div class="public-tabs" role="tablist" aria-label="公开内容类型">
        <button v-for="t in types" :key="t.key" role="tab" :aria-selected="type===t.key" :class="{active:type===t.key}" @click="changeType(t.key)">{{t.label}}</button>
      </div>
      <button v-if="type==='qa'" class="primary" @click="create"><Plus :size="16"/> 新建答疑</button>
      <router-link v-else to="/courses">课程与作业</router-link>
    </div>
    <form class="public-toolbar" @submit.prevent="load(1)"><input v-model="query" class="filter" type="search" placeholder="搜索标题" aria-label="搜索标题" maxlength="100"/><button :disabled="loading"><Search :size="16"/> 查询</button></form>
    <p v-if="error" role="alert" class="notice error">{{error}}</p>
    <div class="table-scroll">
      <table class="public-table"><thead><tr><th>标题</th><th>状态</th><th>排序</th><th>操作</th></tr></thead><tbody>
        <tr v-for="item in items" :key="item.id"><td><strong>{{item.title}}</strong><p class="muted">{{item.summary}}</p></td><td>{{item.isPublished?'已发布':'草稿 / 已下架'}}</td><td>{{item.sort}}</td><td><div class="public-actions"><button @click="edit(item.id)"><Pencil :size="16"/> 编辑</button><button @click="previewItem(item.id)"><Eye :size="16"/> 预览</button><button v-if="item.isPublished" :disabled="busy" @click="unpublish(item)"><CircleSlash :size="16"/> 下架</button></div></td></tr>
      </tbody></table>
    </div>
    <p v-if="loading" class="muted">正在加载…</p><p v-else-if="!items.length" class="muted">暂无{{type==='course'?'公开课程':'公开答疑'}}</p>
    <div class="public-toolbar public-pagination"><span>共 {{total}} 条</span><div class="public-actions"><button :disabled="page===1||loading" @click="load(page-1)" aria-label="上一页" title="上一页"><ChevronLeft :size="18"/></button><span>{{page}}</span><button :disabled="!hasMore||loading" @click="load(page+1)" aria-label="下一页" title="下一页"><ChevronRight :size="18"/></button></div></div>

    <div v-if="form" class="drawer-mask" @click.self="closeEditor">
      <section class="public-editor" role="dialog" aria-modal="true" aria-labelledby="public-editor-title" @keydown.esc="closeEditor">
        <header class="public-toolbar"><h2 id="public-editor-title">{{form.id?'编辑':'新建'}}{{form.type==='course'?'公开课程':'公开答疑'}}</h2><button class="icon-button" aria-label="关闭编辑" title="关闭" @click="closeEditor"><X :size="20"/></button></header>
        <p v-if="editorError" class="notice error" role="alert">{{editorError}}</p>
        <button v-if="editorError&&form.id" :disabled="busy" @click="reloadEditor"><RefreshCw :size="16"/> 重新加载</button>
        <p v-if="editorStatus" role="status" class="muted">{{editorStatus}}</p>
        <form @submit.prevent="save">
          <fieldset :disabled="busy">
          <label>{{form.type==='course'?'课程标题':'问题标题'}}<input v-model="form.title" required maxlength="200"/></label>
          <label>{{form.type==='course'?'摘要':'问题说明'}}<textarea v-model="form.summary" rows="3" maxlength="2000"/></label>
          <label>排序<input v-model.number="form.sort" type="number" min="-2147483648" max="2147483647" step="1" required/></label>
          <div class="public-toolbar"><strong>封面</strong><div class="public-actions"><label class="public-upload"><ImagePlus :size="16"/><span>上传封面</span><input type="file" accept="image/jpeg,image/png,image/webp,image/gif" :disabled="busy" @change="upload($event,null)"/></label><button v-if="form.coverImageId" type="button" aria-label="移除封面" title="移除封面" @click="form.coverImageId=null"><Trash2 :size="16"/></button></div></div>
          <img v-if="form.coverImageId&&imageUrls[form.coverImageId]" class="public-cover" :src="imageUrls[form.coverImageId]" alt="封面"/>
          <h3>{{form.type==='course'?'课程正文':'完整回答'}}</h3>
          <div v-for="(block,i) in form.blocks" :key="block._key" class="public-block">
            <div class="public-toolbar"><span>{{i+1}} · {{block.type==='text'?'文字':'图片'}}</span><div class="public-actions"><button type="button" :disabled="i===0" aria-label="上移段落" title="上移" @click="move(i,-1)"><ArrowUp :size="16"/></button><button type="button" :disabled="i===form.blocks.length-1" aria-label="下移段落" title="下移" @click="move(i,1)"><ArrowDown :size="16"/></button><button type="button" aria-label="删除段落" title="删除" @click="form.blocks.splice(i,1)"><Trash2 :size="16"/></button></div></div>
            <textarea v-if="block.type==='text'" v-model="block.text" rows="6" maxlength="20000" aria-label="正文文字"/>
            <template v-else><img v-if="imageUrls[block.imageId]" :src="imageUrls[block.imageId]" class="public-body-image" alt="正文图片"/><input v-model="block.caption" maxlength="500" placeholder="图片说明（可选）" aria-label="图片说明"/></template>
          </div>
          <div class="public-actions"><button type="button" :disabled="busy||form.blocks.length>=100" @click="addText"><Plus :size="16"/> 添加文字</button><label class="public-upload"><ImagePlus :size="16"/><span>添加图片</span><input type="file" accept="image/jpeg,image/png,image/webp,image/gif" :disabled="busy||form.blocks.length>=100" @change="upload($event,'block')"/></label></div>
          <footer class="public-editor-footer"><button type="button" :disabled="busy" @click="openPreview(form)"><Eye :size="16"/> 预览草稿</button><button :disabled="busy"><Save :size="16"/> 保存草稿</button><button type="button" class="primary" :disabled="busy" @click="publish"><Send :size="16"/> 发布</button></footer>
          </fieldset>
        </form>
      </section>
    </div>
    <div v-if="preview" class="drawer-mask public-preview-mask" @click.self="preview=null"><article class="public-editor public-preview" role="dialog" aria-modal="true" aria-label="公开内容预览" @keydown.esc="preview=null"><header class="public-toolbar"><h2>内容预览</h2><button class="icon-button" aria-label="关闭预览" title="关闭" @click="preview=null"><X :size="20"/></button></header><div v-if="preview.publishedSnapshot" class="public-tabs"><button :class="{active:!previewPublished}" @click="previewPublished=false">草稿</button><button :class="{active:previewPublished}" @click="previewPublished=true">线上版本</button></div><img v-if="previewDoc.coverImageId&&imageUrls[previewDoc.coverImageId]" class="public-body-image" :src="imageUrls[previewDoc.coverImageId]" alt="封面"/><h2>{{previewDoc.title}}</h2><p class="muted public-prose">{{previewDoc.summary}}</p><template v-for="(block,i) in previewDoc.blocks" :key="i"><p v-if="block.type==='text'" class="public-prose">{{block.text}}</p><figure v-else><img :src="imageUrls[block.imageId]" class="public-body-image" :alt="block.caption||'正文图片'"/><figcaption>{{block.caption}}</figcaption></figure></template></article></div>
  </section>
</template>
<script setup>
import {ref,computed,onMounted,onBeforeUnmount,nextTick} from 'vue';
import {onBeforeRouteLeave} from 'vue-router';
import {Plus,Search,Pencil,Eye,CircleSlash,ChevronLeft,ChevronRight,X,ImagePlus,Trash2,ArrowUp,ArrowDown,Save,Send,RefreshCw} from '@lucide/vue';
import api from '../api';
const types=[{key:'qa',label:'公开答疑'},{key:'course',label:'历史课程图文'}];
const type=ref('qa'),query=ref(''),items=ref([]),total=ref(0),page=ref(1),hasMore=ref(false),loading=ref(false),busy=ref(false),error=ref(''),editorError=ref(''),form=ref(null),preview=ref(null),previewPublished=ref(false),imageUrls=ref({});
const editorStatus=ref('');
const previewDoc=computed(()=>previewPublished.value?preview.value?.publishedSnapshot||{}:preview.value||{});
let generation=0,blockKey=0,baseline='',active=true,lastFocus;
const dirty=()=>form.value&&JSON.stringify(payload())!==baseline;
function payload(){const f=form.value;return {type:f.type,title:f.title,summary:f.summary,sort:f.sort,coverImageId:f.coverImageId||null,blocks:f.blocks.map(({_key,...b})=>b),...(f.id?{revision:f.revision}:{})};}
async function load(p=page.value){const turn=++generation;loading.value=true;error.value='';try{const r=await api.get('/admin/public-contents',{params:{type:type.value,q:query.value,page:p}});if(active&&turn===generation){items.value=r.items;total.value=r.total;page.value=r.page;hasMore.value=r.hasMore;}}catch(e){if(active&&turn===generation)error.value=e.message;}finally{if(turn===generation)loading.value=false;}}
function changeType(t){type.value=t;query.value='';load(1);}
function setForm(doc){lastFocus=document.activeElement;form.value={...doc,blocks:(doc.blocks||[]).map(b=>({...b,_key:++blockKey}))};baseline=JSON.stringify(payload());editorError.value='';editorStatus.value='';loadImages(doc);nextTick(()=>document.querySelector('.public-editor input')?.focus());}
function create(){setForm({type:type.value,title:'',summary:'',sort:0,coverImageId:null,blocks:[{type:'text',text:''}]});}
async function edit(id){try{setForm(await api.get('/admin/public-contents/'+id));}catch(e){error.value=e.message;}}
function reloadEditor(){if(!busy.value&&(!dirty()||confirm('重新加载会放弃未保存的修改，是否继续？')))edit(form.value.id);}
function closeEditor(){if(busy.value)return;if(dirty()&&!confirm('放弃未保存的修改？'))return;form.value=null;lastFocus?.focus();}
function addText(){form.value.blocks.push({type:'text',text:'',_key:++blockKey});}
function move(i,delta){const blocks=form.value.blocks;[blocks[i],blocks[i+delta]]=[blocks[i+delta],blocks[i]];}
async function loadImage(id){if(!id||imageUrls.value[id])return;const token=localStorage.getItem('gcw_admin_token');const res=await fetch('/api/admin/public-contents/images/'+id,{headers:{Authorization:'Bearer '+token},cache:'no-store'});if(!res.ok)throw new Error('图片读取失败');const blob=await res.blob();if(!active||token!==localStorage.getItem('gcw_admin_token'))return;const url=URL.createObjectURL(blob);if(imageUrls.value[id])URL.revokeObjectURL(url);else imageUrls.value[id]=url;}
async function loadImages(doc){const ids=new Set([doc.coverImageId,...(doc.blocks||[]).filter(b=>b.type==='image').map(b=>b.imageId),doc.publishedSnapshot?.coverImageId,...(doc.publishedSnapshot?.blocks||[]).filter(b=>b.type==='image').map(b=>b.imageId)]);try{await Promise.all([...ids].filter(Boolean).map(loadImage));}catch(e){editorError.value=e.message;}}
async function upload(event,target){const file=event.target.files?.[0];event.target.value='';if(!file||busy.value)return;busy.value=true;editorError.value='';try{const data=new FormData();data.append('file',file);const r=await api.post('/admin/public-contents/images',data);await loadImage(r.id);if(target==='block')form.value.blocks.push({type:'image',imageId:r.id,caption:'',_key:++blockKey});else form.value.coverImageId=r.id;}catch(e){editorError.value=e.message;}finally{busy.value=false;}}
async function persist(){const r=form.value.id?await api.put('/admin/public-contents/'+form.value.id,payload()):await api.post('/admin/public-contents',payload());form.value={...r,blocks:r.blocks.map(b=>({...b,_key:++blockKey}))};baseline=JSON.stringify(payload());return r;}
async function save(){if(busy.value)return;busy.value=true;editorError.value='';editorStatus.value='';try{await persist();editorStatus.value='草稿已保存';await load();}catch(e){editorError.value=e.message;}finally{busy.value=false;}}
async function publish(){if(busy.value)return;busy.value=true;editorError.value='';editorStatus.value='';try{const draft=await persist();const r=await api.post('/admin/public-contents/'+draft.id+'/publish',{revision:draft.revision});form.value={...r,blocks:r.blocks.map(b=>({...b,_key:++blockKey}))};baseline=JSON.stringify(payload());editorStatus.value='已发布';await load();}catch(e){editorError.value=e.message;}finally{busy.value=false;}}
async function unpublish(item){if(busy.value||!confirm('下架后所有用户将无法继续读取这条公开内容，确定下架？'))return;busy.value=true;try{await api.post('/admin/public-contents/'+item.id+'/unpublish',{revision:item.revision});await load();}catch(e){error.value=e.message;}finally{busy.value=false;}}
function openPreview(doc){previewPublished.value=false;preview.value=JSON.parse(JSON.stringify(doc));loadImages(doc);}
async function previewItem(id){try{openPreview(await api.get('/admin/public-contents/'+id+'/preview'));}catch(e){error.value=e.message;}}
function beforeUnload(event){if(dirty()){event.preventDefault();event.returnValue='';}}
onBeforeRouteLeave(()=>!busy.value&&(!dirty()||confirm('放弃未保存的修改？')));
onMounted(()=>{load(1);window.addEventListener('beforeunload',beforeUnload);});
onBeforeUnmount(()=>{active=false;generation++;Object.values(imageUrls.value).forEach(URL.revokeObjectURL);window.removeEventListener('beforeunload',beforeUnload);});
defineExpose({refreshData:()=>{if(!form.value&&!preview.value)return load();}});
</script>
<style scoped>
.public-editor fieldset{border:0;padding:0;margin:0;min-width:0}
.public-toolbar,.public-actions,.public-tabs,.public-upload{display:flex;align-items:center;gap:8px;flex-wrap:wrap}.public-toolbar{justify-content:space-between;margin:0 0 16px}.public-tabs{border-bottom:1px solid var(--line)}.public-tabs button{background:transparent;border:0;border-radius:0;padding:12px;color:inherit}.public-tabs button.active{border-bottom:2px solid var(--ink);font-weight:700}.public-contents button,.public-upload{display:inline-flex;align-items:center;justify-content:center;gap:6px}.public-table{width:100%;table-layout:fixed}.public-table th:first-child{width:42%}.public-table th:last-child{width:30%}.public-table p{margin:6px 0;overflow-wrap:anywhere}.public-pagination{margin-top:16px}.public-editor{position:absolute;right:0;top:0;bottom:0;width:min(760px,100%);overflow:auto;background:var(--gcw-legacy-ffffff,#fff);padding:24px;box-sizing:border-box}.public-editor h2{font-size:20px;margin:0}.public-editor h3{font-size:17px;margin:24px 0 12px}.public-editor label:not(.public-upload){display:block;margin-bottom:16px}.public-editor input:not([type=file]),.public-editor textarea{display:block;box-sizing:border-box;width:100%;margin-top:6px}.public-editor textarea{resize:vertical}.public-block{border-top:1px solid var(--line);padding:16px 0}.public-upload{position:relative;padding:8px 12px;border:1px solid var(--line);border-radius:6px;cursor:pointer}.public-upload input{position:absolute;inset:0;opacity:0;cursor:pointer;width:100%;max-width:100%}.public-cover{width:180px;height:120px;object-fit:contain}.public-body-image{display:block;max-width:100%;max-height:560px;object-fit:contain;margin:12px 0}.public-editor-footer{position:sticky;bottom:-24px;margin-top:24px;display:flex;gap:8px;flex-wrap:wrap;justify-content:flex-end;background:var(--gcw-legacy-ffffff,#fff);border-top:1px solid var(--line);padding:16px 0}.public-preview-mask{z-index:130}.public-prose{white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.9}.public-preview figure{margin:20px 0}.public-preview figcaption{color:var(--gcw-legacy-71866a,#71866a);font-size:13px}.public-preview h2{overflow-wrap:anywhere}.public-preview .public-toolbar{position:sticky;top:-24px;background:var(--gcw-legacy-ffffff,#fff);padding:12px 0;z-index:1}button:disabled{cursor:not-allowed;opacity:.5}@media(max-width:767px){.public-table{table-layout:auto;min-width:620px}.public-editor{padding:16px}.public-editor-footer{bottom:-16px}.public-preview .public-toolbar{top:-16px}.public-actions{gap:6px}.public-toolbar input{min-width:0;max-width:100%}.public-editor h2{font-size:18px}}
</style>
