<template>
  <section class="badge-themes">
    <div class="row between bt-toolbar"><h2>徽章图片主题</h2><button class="primary" @click="createOpen=true"><Plus :size="17"/> 新建主题</button></div>
    <p v-if="error" class="notice error" role="alert">{{error}}</p>
    <p v-if="message" class="notice" role="status">{{message}}</p>
    <div v-if="loading" role="status">加载中…</div>
    <div class="bt-theme-list">
      <article v-for="theme in themes" :key="theme.id" class="card bt-theme">
        <div><h3>{{theme.name}}<span v-if="theme.id===active.themeId">（当前启用）</span></h3><small>{{theme.status==='draft'?'草稿':'已发布'}} · v{{theme.revision}}</small></div>
        <div class="row bt-actions"><button :disabled="busy" @click="open(theme.id)"><component :is="theme.status==='draft'?Pencil:Eye" :size="16"/>{{theme.status==='draft'?'编辑':'预览'}}</button><button :disabled="busy" @click="copy(theme)"><Copy :size="16"/>复制</button><div class="bt-lifecycle"><button v-if="theme.status==='draft'" class="primary bt-switch" :disabled="busy" @click="publish(theme)">发布</button><button v-else class="primary bt-switch" :disabled="busy||theme.id===active.themeId" @click="activate(theme)"><Check :size="17"/>{{theme.id===active.themeId?'已启用':'启用'}}</button><button class="danger bt-delete" :disabled="busy||!!deleteReason(theme)" :title="deleteReason(theme)||'删除主题'" :aria-label="'删除 '+theme.name" @click="remove(theme)"><Trash2 :size="17"/>删除</button></div></div>
      </article>
    </div>
    <div v-if="createOpen" class="drawer-mask" @click.self="createOpen=false"><form class="drawer" @submit.prevent="create()"><div class="row between"><h2>新建图片主题</h2><button type="button" class="bt-icon" title="关闭" aria-label="关闭" @click="createOpen=false"><X/></button></div><label>主题名称<input v-model.trim="newName" required maxlength="120"/></label><button class="primary" :disabled="busy">创建草稿</button></form></div>
    <div v-if="editor" class="drawer-mask bt-mask" @click.self="closeEditor">
      <section ref="drawer" class="drawer bt-drawer" role="dialog" aria-modal="true" aria-label="徽章主题编辑" @keydown.esc.stop="closeEditor">
        <header class="row between bt-toolbar"><div><h2>{{editor.theme.name}}</h2><small>{{isDraft?'草稿':'已发布'}} · v{{editor.theme.revision}}{{dirty?' · 未保存':''}}</small></div><button class="bt-icon" aria-label="关闭编辑" title="关闭编辑" @click="closeEditor"><X/></button></header>
        <p v-if="editorError" class="notice error" role="alert">{{editorError}}</p>
        <template v-if="isDraft">
          <label>主题名称<input v-model="name" maxlength="120" @input="changed"/></label>
          <div class="bt-toolbar row"><button :disabled="busy" @click="pickZip"><FolderArchive :size="17"/>导入 ZIP</button><button :disabled="busy" @click="pickSingle(null)"><ImagePlus :size="17"/>上传单图</button><button class="bt-icon" :disabled="!undo||busy" title="撤销上次调整" aria-label="撤销上次调整" @click="undoMove"><Undo2 :size="19"/></button><button class="primary" :disabled="!dirty||busy" @click="save"><Save :size="17"/>保存草稿</button></div>
          <input ref="zipInput" type="file" accept=".zip,application/zip" hidden @change="fileSelected($event,true)"/>
          <input ref="imageInput" type="file" accept="image/png,.png" hidden @change="fileSelected($event,false)"/>
          <div v-if="uploadTask" class="bt-upload" role="status"><span>{{uploadTask.file.name}}</span><progress :value="progress" max="100"/><span>{{progress}}%</span><button v-if="uploading" class="bt-icon" title="取消上传" aria-label="取消上传" @click="abortUpload"><X :size="18"/></button><button v-else :disabled="busy" @click="sendUpload"><RotateCcw :size="17"/>重试</button></div>
          <div v-if="report" class="bt-import">
            <div class="row between"><h3>导入确认</h3><button class="bt-icon" title="关闭导入结果" aria-label="关闭导入结果" @click="report=null"><X :size="18"/></button></div>
            <div v-for="(entry,index) in report.entries" :key="index" class="bt-import-row">
              <input v-if="entry.targetKey" v-model="entry.selected" type="checkbox" :aria-label="'确认替换 '+badgeName(entry.targetKey)"/>
              <img v-if="entry.url" :src="entry.url" alt="候选图片"/>
              <div class="bt-import-text"><b>{{entry.filename}}</b><small>{{statusName(entry.status)}}{{entry.reason?' · '+entry.reason:''}}</small><span v-if="entry.targetKey">{{badgeName(entry.targetKey)}}</span></div>
              <div v-if="entry.targetKey" class="bt-replacement"><img v-if="art(slotFor(entry.targetKey))" :src="art(slotFor(entry.targetKey))" alt="当前图片"/><span>→</span><img :src="entry.url" alt="替换图片"/></div>
            </div>
            <button class="primary" :disabled="busy||!report.entries.some(e=>e.targetKey&&e.selected)" @click="confirmImport"><Check :size="17"/>确认应用所选图片</button>
          </div>
        </template>
        <h3>徽章槽位</h3>
        <div class="bt-slots">
          <article v-for="badge in editor.catalog" :key="badge.key" :data-badge-target="badge.key" class="bt-slot" :class="{'bt-drop':drag?.target===badge.key}">
            <div class="row between"><div class="bt-slot-title"><b>{{badge.name}}</b><small>{{badge.hidden?'隐藏盲盒':'普通'}}{{badge.enabled?'':' · 未启用'}}</small></div><button v-if="isDraft&&hasArt(slotFor(badge.key))" class="bt-icon bt-grip" :disabled="busy" title="拖动图片" :aria-label="'拖动 '+badge.name+' 图片'" @pointerdown="startDrag($event,{key:badge.key})"><GripVertical :size="20"/></button></div>
            <div class="bt-art"><img v-if="art(slotFor(badge.key))" :src="art(slotFor(badge.key))" :alt="badge.name"/><Image v-else :size="32"/></div>
            <small class="bt-key">{{badge.key}}</small>
            <template v-if="isDraft"><div class="bt-slot-buttons"><button :disabled="busy" :aria-label="(hasArt(slotFor(badge.key))?'替换 ':'上传 ')+badge.name" @click="pickSingle(badge.key)"><Upload :size="16"/>{{hasArt(slotFor(badge.key))?'替换':'上传'}}</button><button v-if="hasArt(slotFor(badge.key))" class="bt-icon" :disabled="busy" :title="'移回待分配区 '+badge.name" :aria-label="'移回待分配区 '+badge.name" @click="clearSlot(badge.key)"><Unlink :size="16"/></button></div>
              <select v-if="hasArt(slotFor(badge.key))" :disabled="busy" :aria-label="'交换 '+badge.name+' 到'" value="" @change="selectMove($event,{key:badge.key})"><option value="">交换到…</option><option v-for="target in editor.catalog.filter(x=>x.key!==badge.key)" :key="target.key" :value="target.key">{{target.name}}</option></select>
            </template>
          </article>
        </div>
        <template v-if="isDraft&&pendingImages.length"><h3>待分配图片 · {{pendingImages.length}}</h3><div class="bt-pending"><article v-for="image in pendingImages" :key="image.id"><button class="bt-icon bt-grip" :disabled="busy" title="拖动分配" :aria-label="'拖动 '+image.filename" @pointerdown="startDrag($event,{imageId:image.id})"><GripVertical :size="20"/></button><img :src="image.url" :alt="image.filename"/><small>{{image.filename}}</small><select :disabled="busy" :aria-label="'分配 '+image.filename+' 到'" value="" @change="selectMove($event,{imageId:image.id})"><option value="">分配到…</option><option v-for="badge in editor.catalog" :key="badge.key" :value="badge.key">{{badge.name}}</option></select></article></div></template>
        <footer class="row bt-toolbar"><button :disabled="dirty||busy" @click="previewSaved"><Eye :size="17"/>预览已保存版本</button><button v-if="!isDraft" :disabled="busy" @click="copy(editor.theme)"><Copy :size="17"/>复制为草稿</button><button v-if="isDraft" class="primary" :disabled="dirty||busy" @click="publish(editor.theme)"><Check :size="17"/>发布主题</button></footer>
      </section>
    </div>
    <div v-if="preview" class="drawer-mask bt-preview-mask" @click.self="preview=null"><section class="drawer bt-preview-drawer" role="dialog" aria-modal="true" aria-label="启用前预览" @keydown.esc.stop="preview=null">
      <header class="row between bt-toolbar"><h2>{{preview.theme.name}} · 预览</h2><button class="bt-icon" title="关闭预览" aria-label="关闭预览" @click="preview=null"><X/></button></header>
      <div class="row bt-toolbar"><div class="bt-segment" role="group" aria-label="主题对照"><button :class="{primary:!previewCurrent}" @click="previewCurrent=false">此主题</button><button :class="{primary:previewCurrent}" @click="previewCurrent=true">当前主题</button></div><label class="bt-check"><input v-model="previewUnlocked" type="checkbox"/>已获得</label></div>
      <div class="bt-preview-layout"><BadgeThemePreview :catalog="preview.catalog" :slots="previewCurrent?preview.currentSlots:preview.slots" :images="preview.images" :unlocked="previewUnlocked"/>
        <div class="bt-activate"><p v-if="preview.missing.length" class="notice error">缺少有效图片：{{preview.missing.join('、')}}</p><p v-if="previewError" class="notice error" role="alert">{{previewError}}</p><button v-if="preview.theme.status==='draft'" class="primary" :disabled="busy||preview.missing.length>0||previewCurrent" @click="publish(preview.theme)"><Check :size="17"/>发布主题</button><p v-else class="muted">{{preview.theme.id===active.themeId?'当前已启用':'已发布，可返回列表单独启用'}}</p></div>
      </div>
    </section></div>
    <div v-if="drag" class="bt-drag-label" :style="{left:drag.x+12+'px',top:drag.y+12+'px'}">{{drag.target?'松开以调整':'拖到徽章槽位'}}</div>
  </section>
</template>

<script setup>
import {ref,computed,onMounted,onBeforeUnmount} from 'vue';
import {onBeforeRouteLeave} from 'vue-router';
import {Plus,X,Copy,Eye,Pencil,FolderArchive,ImagePlus,Undo2,Save,RotateCcw,Check,GripVertical,Image,Upload,Unlink,Trash2} from '@lucide/vue';
import api from '../api';
import {moveArtwork} from '../badge-mapping.mjs';
import {publishThemeVersion,activateThemeVersion,activeThemeFirst,themeDeleteReason,deleteThemeVersion} from '../theme-lifecycle.mjs';
import BadgeThemePreview from './BadgeThemePreview.vue';
const themes=ref([]),active=ref({}),loading=ref(false),error=ref(''),message=ref(''),busy=ref(false),createOpen=ref(false),newName=ref('');
const editor=ref(null),name=ref(''),slots=ref([]),dirty=ref(false),editorError=ref(''),undo=ref(null),report=ref(null),drawer=ref(null);
const preview=ref(null),previewCurrent=ref(false),previewUnlocked=ref(true),previewError=ref('');
const zipInput=ref(null),imageInput=ref(null),uploadTask=ref(null),uploading=ref(false),progress=ref(0),drag=ref(null);
let singleTarget=null,controller,dragFrame;
const isDraft=computed(()=>editor.value?.theme.status==='draft');
const pendingImages=computed(()=>editor.value?.images.filter(i=>!slots.value.some(s=>s.imageId===i.id))||[]);
const statusName=status=>({matched:'已匹配',conflict:'需处理冲突',unassigned:'待分配',invalid:'无效图片',ignored:'已忽略'})[status]||status;
const slotFor=key=>slots.value.find(s=>s.key===key)||{key};
const badgeName=key=>editor.value?.catalog.find(b=>b.key===key)?.name||key;
const hasArt=slot=>!!(slot?.imageId||slot?.builtinPath);
const builtinUrl=path=>path?'/admin/badge-builtins/'+path.split('/').pop():'';
function art(slot){return slot?.imageId?editor.value?.images.find(i=>i.id===slot.imageId)?.url||'':builtinUrl(slot?.builtinPath);}
async function load(){loading.value=true;error.value='';try{const data=await api.get('/admin/badge-themes');themes.value=activeThemeFirst(data.themes,data.active.themeId);active.value=data.active;}catch(e){error.value=e.message;}finally{loading.value=false;}}
async function create(copyFrom){busy.value=true;error.value='';try{const data=await api.post('/admin/badge-themes',{name:newName.value,copyFrom});createOpen.value=false;newName.value='';await load();accept(data);}catch(e){error.value=e.message;}finally{busy.value=false;}}
async function copy(theme){if(!canClose())return;newName.value=(theme.name+' · 副本').slice(0,120);await create(theme.id);}
function accept(data){editor.value=data;name.value=data.theme.name;slots.value=data.catalog.map(b=>({key:b.key,...(data.slots.find(s=>s.key===b.key)||{})}));dirty.value=false;undo.value=null;editorError.value='';report.value=null;uploadTask.value=null;preview.value=null;}
async function open(id){if(!canClose())return;busy.value=true;try{const data=await api.get('/admin/badge-themes/'+id);if(data.theme.status==='draft')accept(data);else await showPreview(data.theme);}catch(e){error.value=e.message;}finally{busy.value=false;}}
function canClose(){return !uploading.value&&(!dirty.value||window.confirm('当前草稿调整尚未保存，确认离开？'));}
defineExpose({canClose});
function closeEditor(){if(canClose()){editor.value=null;report.value=null;uploadTask.value=null;}}
function changed(){dirty.value=true;preview.value=null;}
function adjust(source,key){const next=moveArtwork(slots.value,source,key);if(next===slots.value)return;undo.value=structuredClone(slots.value.map(s=>({...s})));slots.value=next;changed();}
function clearSlot(key){undo.value=slots.value.map(s=>({...s}));slots.value=slots.value.map(s=>s.key===key?{key,imageId:null,builtinPath:null}:s);changed();}
function undoMove(){if(undo.value){slots.value=undo.value;undo.value=null;changed();}}
function selectMove(event,source){adjust(source,event.target.value);event.target.value='';}
async function save(){busy.value=true;editorError.value='';try{const result=await api.put('/admin/badge-themes/'+editor.value.theme.id,{name:name.value,revision:editor.value.theme.revision,slots:slots.value.map(({key,imageId,builtinPath})=>({key,imageId,builtinPath}))});accept(result);await load();}catch(e){editorError.value=e.message;}finally{busy.value=false;}}
function pickZip(){zipInput.value.value='';zipInput.value.click();}
function pickSingle(key){singleTarget=key;imageInput.value.value='';imageInput.value.click();}
async function fileSelected(event,zip){const file=event.target.files[0];if(!file)return;uploadTask.value={file,zip,target:zip?null:singleTarget,requestId:crypto.randomUUID().replaceAll('-',''),revision:editor.value.theme.revision};await sendUpload();}
async function sendUpload(){if(!uploadTask.value||busy.value)return;const task=uploadTask.value;busy.value=true;uploading.value=true;progress.value=0;editorError.value='';controller=new AbortController();
  try{const form=new FormData();form.append('file',task.file);form.append('requestId',task.requestId);form.append('revision',task.revision);
    const result=await api.post('/admin/badge-themes/'+editor.value.theme.id+(task.zip?'/imports/zip':'/images'),form,{timeout:300000,signal:controller.signal,onUploadProgress:e=>{progress.value=Math.round(e.total?e.loaded/e.total*100:0);}});
    const latest=await api.get('/admin/badge-themes/'+editor.value.theme.id);editor.value.images=latest.images;editor.value.catalog=latest.catalog;editor.value.theme.revision=result.revision;
    if(latest.theme.revision!==result.revision)editorError.value='主题已被其他管理员更新，当前调整仍保留；请重新打开最新版本后再保存。';
    // Keep unsaved mapping; an upload only adds candidates and invalidates the previous preview.
    for(const badge of latest.catalog)if(!slots.value.some(s=>s.key===badge.key))slots.value.push({key:badge.key});
    report.value={entries:result.entries.map(e=>({...e,targetKey:task.target&&e.imageId?task.target:e.status==='matched'?e.matches[0]:null,selected:true}))};preview.value=null;uploadTask.value=null;
  }catch(e){editorError.value=controller.signal.aborted?'上传已取消，可重试同一文件。':e.message;}finally{uploading.value=false;busy.value=false;controller=null;}}
function abortUpload(){controller?.abort();}
function confirmImport(){undo.value=slots.value.map(s=>({...s}));let next=slots.value;for(const entry of report.value.entries)if(entry.selected&&entry.targetKey)next=moveArtwork(next,{imageId:entry.imageId},entry.targetKey);slots.value=next;report.value=null;changed();}
async function showPreview(theme){preview.value=await api.get('/admin/badge-themes/'+theme.id+'/preview',{params:{revision:theme.revision}});previewCurrent.value=false;previewUnlocked.value=true;previewError.value='';}
async function previewSaved(){busy.value=true;editorError.value='';try{await showPreview(editor.value.theme);}catch(e){editorError.value=e.message;}finally{busy.value=false;}}
async function publish(theme){if(busy.value)return;busy.value=true;error.value='';editorError.value='';previewError.value='';message.value='';try{const result=await publishThemeVersion(api,'badges',theme);if(preview.value?.theme.id===theme.id)preview.value.theme=result.theme;if(editor.value?.theme.id===theme.id){editor.value.theme=result.theme;dirty.value=false;}await load();message.value='已发布：'+theme.name+'。可预览后在列表单独启用。';}catch(e){(preview.value?previewError:editor.value?editorError:error).value=e.message;}finally{busy.value=false;}}
async function activate(theme){if(busy.value||theme.id===active.value.themeId)return;busy.value=true;error.value='';message.value='';try{await activateThemeVersion(api,'badges',theme,active.value);message.value='已启用：'+theme.name;await load();}catch(e){error.value=e.message;}finally{busy.value=false;}}
const deleteReason=theme=>themeDeleteReason("badges",theme,active.value);
async function remove(theme){if(busy.value||deleteReason(theme))return;busy.value=true;error.value="";message.value="";try{if(!await deleteThemeVersion(api,"badges",theme,active.value,text=>window.confirm(text)))return;if(editor.value?.theme.id===theme.id)editor.value=null;if(preview.value?.theme.id===theme.id)preview.value=null;message.value="已删除："+theme.name;await load();}catch(e){error.value=e.message;}finally{busy.value=false;}}
function startDrag(event,source){if(event.button!==0||busy.value)return;event.preventDefault();event.currentTarget.setPointerCapture(event.pointerId);drag.value={source,pointerId:event.pointerId,target:null,x:event.clientX,y:event.clientY};window.addEventListener('pointermove',moveDrag,{passive:false});window.addEventListener('pointerup',endDrag);window.addEventListener('pointercancel',cancelDrag);dragFrame=requestAnimationFrame(scrollDrag);}
function moveDrag(event){if(!drag.value||event.pointerId!==drag.value.pointerId)return;event.preventDefault();drag.value.x=event.clientX;drag.value.y=event.clientY;drag.value.target=document.elementFromPoint(event.clientX,event.clientY)?.closest('[data-badge-target]')?.dataset.badgeTarget||null;}
function scrollDrag(){if(!drag.value)return;const el=drawer.value;if(el){const r=el.getBoundingClientRect(),y=drag.value.y;if(y<r.top+80)el.scrollTop-=12;else if(y>r.bottom-80)el.scrollTop+=12;drag.value.target=document.elementFromPoint(drag.value.x,y)?.closest('[data-badge-target]')?.dataset.badgeTarget||null;}dragFrame=requestAnimationFrame(scrollDrag);}
function endDrag(event){if(drag.value&&event.pointerId===drag.value.pointerId&&drag.value.target)adjust(drag.value.source,drag.value.target);cancelDrag();}
function cancelDrag(){drag.value=null;cancelAnimationFrame(dragFrame);window.removeEventListener('pointermove',moveDrag);window.removeEventListener('pointerup',endDrag);window.removeEventListener('pointercancel',cancelDrag);}
function unload(event){if(dirty.value||uploading.value){event.preventDefault();event.returnValue='';}}
onBeforeRouteLeave(()=>canClose());onMounted(()=>{load();window.addEventListener('beforeunload',unload);});onBeforeUnmount(()=>{controller?.abort();cancelDrag();window.removeEventListener('beforeunload',unload);});
</script>

<style scoped>
.bt-lifecycle{display:flex;align-items:center;gap:8px;flex-shrink:0}.bt-delete{padding-inline:10px}.bt-delete:disabled{opacity:.55}

.bt-switch{min-width:84px}.bt-switch:disabled{opacity:.65}.bt-actions{flex-shrink:0}@media(max-width:1100px){.badge-themes .bt-theme{align-items:flex-start;flex-direction:column}.bt-actions{width:100%}.bt-lifecycle{margin-left:auto}}
.bt-theme>div:first-child{min-width:0;overflow-wrap:anywhere}.bt-theme h3>span{display:inline-block}
.badge-themes{min-width:0}.badge-themes h2,.badge-themes h3{margin:0}.badge-themes h3{font-size:16px;margin:16px 0 10px}.badge-themes button{display:inline-flex;align-items:center;justify-content:center;gap:6px;min-height:44px}.badge-themes .bt-icon{width:44px;height:44px;padding:10px;flex-shrink:0}.bt-toolbar{gap:10px;margin-bottom:18px;flex-wrap:wrap}.bt-theme-list{display:grid;gap:12px}.bt-theme{display:flex;align-items:center;justify-content:space-between;gap:14px;margin:0}.bt-actions{flex-wrap:wrap;gap:8px}.bt-drawer{width:min(1100px,100%);max-width:100%;overflow:auto;overscroll-behavior:contain}.bt-preview-drawer{width:min(900px,100%);max-width:100%}.bt-slots{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:12px}.bt-slot{padding:12px;border:1px solid var(--line);border-radius:8px;background:var(--gcw-legacy-ffffff, #fff);min-width:0}.bt-slot-title{min-width:0}.bt-slot-title b,.bt-slot-title small{display:block;overflow-wrap:anywhere}.bt-slot-title small{font-size:12px;color:var(--gcw-legacy-71816b, #71816b)}.bt-art{height:116px;display:flex;align-items:center;justify-content:center;color:var(--gcw-legacy-a7b2a1, #a7b2a1)}.bt-art img{width:104px;height:114.4px;object-fit:contain}.bt-key{display:block;overflow-wrap:anywhere;margin-bottom:8px}.bt-slot-buttons{display:flex;gap:6px;margin-bottom:8px}.bt-slot select{width:100%;min-height:44px;max-width:100%}.bt-grip{touch-action:none;cursor:grab}.bt-drop{outline:3px solid var(--sage);outline-offset:-3px;background:var(--gcw-legacy-f0f5eb, #f0f5eb)}.bt-pending{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:10px}.bt-pending article{display:grid;grid-template-columns:44px 1fr;gap:8px;padding:10px;border:1px dashed var(--line);border-radius:8px;min-width:0}.bt-pending img{width:76px;height:83.6px;object-fit:contain}.bt-pending small,.bt-pending select{grid-column:1/-1;min-width:0;overflow-wrap:anywhere}.bt-upload{display:flex;gap:8px;align-items:center;flex-wrap:wrap;margin:14px 0}.bt-upload>span:first-child{width:100%;overflow-wrap:anywhere}.bt-upload progress{flex:1;min-width:60px;accent-color:var(--sage)}.bt-import{border-block:1px solid var(--line);padding:12px 0;margin-bottom:20px}.bt-import-row{display:flex;align-items:center;gap:10px;padding:10px 0;border-bottom:1px solid var(--line)}.bt-import-row>img{width:44px;height:44px;object-fit:contain}.bt-import-row>input,.bt-check input{width:20px;height:20px;flex-shrink:0}.bt-import-text{flex:1;min-width:0}.bt-import-text b,.bt-import-text small,.bt-import-text span{display:block;overflow-wrap:anywhere}.bt-import-text small{color:var(--gcw-legacy-71816b, #71816b)}.bt-replacement{display:flex;align-items:center;gap:8px}.bt-replacement img{width:44px;height:44px;object-fit:contain}.bt-drag-label{position:fixed;z-index:10000;pointer-events:none;background:var(--ink);color:white;padding:6px 10px;border-radius:4px;font-size:13px}.bt-preview-mask{z-index:130}.bt-preview-layout{display:grid;grid-template-columns:minmax(0,390px) minmax(0,1fr);gap:22px;align-items:start}.bt-preview-layout>*{min-width:0}.bt-segment{display:flex;gap:4px}.bt-check{display:flex;align-items:center;gap:8px;margin:0}.bt-activate button{width:100%}.bt-mask footer{margin-top:22px}.badge-themes input[type=file][hidden]{display:none}.badge-themes label>input{margin-bottom:16px}.badge-themes small{letter-spacing:0}
@media(max-width:767px){.bt-drawer,.bt-preview-drawer{width:100%;padding:18px 14px}.bt-slots,.bt-pending{grid-template-columns:repeat(2,minmax(0,1fr));gap:8px}.bt-slot{padding:10px}.bt-slot-title b{font-size:14px}.bt-slot .row{gap:2px}.bt-art{height:104px}.bt-art img{width:88px;height:96.8px}.bt-slot-buttons{flex-wrap:wrap}.bt-slot-buttons>button:first-child{flex:1;padding-inline:8px}.bt-preview-layout{display:flex;flex-direction:column}.bt-preview-layout>*{width:100%}.bt-theme{align-items:flex-start;flex-direction:column}.bt-import-row{flex-wrap:wrap}.bt-import-text{flex-basis:calc(100% - 90px)}.bt-replacement{margin-left:auto}.bt-preview-mask .bt-toolbar{align-items:flex-start}.bt-pending img{width:64px;height:70.4px}.bt-pending article{padding:6px;gap:4px}.bt-toolbar button{white-space:normal}.bt-theme-list .bt-actions{width:100%}}
</style>
