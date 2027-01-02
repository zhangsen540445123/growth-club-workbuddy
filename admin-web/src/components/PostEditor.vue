<template>
  <div class="post-editor">
    <fieldset ref="toolbar" class="post-editor-tools" :disabled="busy||disabled" role="toolbar" aria-label="笔记排版">
      <select class="ql-header" title="段落格式" aria-label="段落格式"><option value="" selected>正文</option><option value="1">大标题</option><option value="2">小标题</option></select>
      <button type="button" class="ql-bold" title="加粗" aria-label="加粗"><Bold :size="18"/></button>
      <button type="button" class="ql-list" value="bullet" title="项目符号" aria-label="项目符号"><List :size="18"/></button>
      <button type="button" class="ql-list" value="ordered" title="编号列表" aria-label="编号列表"><ListOrdered :size="18"/></button>
      <button type="button" class="ql-image" title="插入图片" aria-label="插入图片"><ImagePlus :size="18"/></button>
      <button type="button" class="ql-clean" title="清除格式" aria-label="清除格式"><RemoveFormatting :size="18"/></button>
      <input ref="picker" class="post-image-picker" type="file" accept="image/jpeg,image/png,image/webp,image/gif" multiple aria-label="选择笔记配图" @change="upload"/>
    </fieldset>
    <div ref="editor" class="post-editor-body"/>
    <div class="post-editor-status"><span>{{busy?'正在上传配图…':textLength+' 字'}}</span><span>{{imageCount}} / 20 张配图</span></div>
    <p v-if="error" class="notice" role="alert">{{error}}</p>
  </div>
</template>
<script setup>
import {ref,onMounted,onBeforeUnmount,watch} from 'vue';
import Quill from 'quill';import 'quill/dist/quill.core.css';
import {Bold,List,ListOrdered,ImagePlus,RemoveFormatting} from '@lucide/vue';
import api from '../api';import {cleanPostHtml,postImageKey,createPostImages} from '../post-rich-text';
const BaseImage=Quill.import('formats/image');
// Keep permanent file references separate from authenticated blob previews.
class PostImage extends BaseImage{
  static create(value){const node=super.create('');node.setAttribute('data-source',value);node.setAttribute('alt','笔记配图');return node;}
  static value(node){return node.getAttribute('data-source');}
}
Quill.register('formats/image',PostImage,true);
const props=defineProps({modelValue:{type:String,default:''},plainText:{type:String,default:''},disabled:Boolean}),emit=defineEmits(['update:modelValue','text','busy']);
const toolbar=ref(null),editor=ref(null),picker=ref(null),busy=ref(false),error=ref(''),textLength=ref(0),imageCount=ref(0);
const images=createPostImages();let quill,active=true,insertAt=0;
function changed(){
  const html=cleanPostHtml(quill.root.innerHTML),text=quill.getText().trim();
  textLength.value=text.length;imageCount.value=quill.root.querySelectorAll('img').length;
  emit('update:modelValue',html);emit('text',text);previews();
}
async function previews(){
  const nodes=Array.from(quill.root.querySelectorAll('img[data-source]')).filter(node=>!node.getAttribute('src')?.startsWith('blob:'));
  await Promise.all(nodes.map(async node=>{try{const source=node.dataset.source,url=await images.load(source);if(active&&node.isConnected&&node.dataset.source===source)node.src=url;}catch(e){if(active)error.value=e.message;}}));
}
function chooseImage(){if(busy.value||props.disabled)return;insertAt=(quill.getSelection(true)||{index:quill.getLength()-1}).index;picker.value.click();}
async function upload(event){
  if(busy.value||props.disabled)return;const files=Array.from(event.target.files||[]);event.target.value='';error.value='';if(!files.length)return;
  if(files.length+quill.root.querySelectorAll('img').length>20){error.value='每篇笔记最多插入 20 张图片';return;}
  if(files.some(file=>!['image/jpeg','image/png','image/webp','image/gif'].includes(file.type)||file.size>2*1024*1024)){error.value='请选择 2 MB 以内的 JPG、PNG、WebP 或 GIF 图片';return;}
  busy.value=true;emit('busy',true);quill.enable(false);
  try{for(const file of files){
    const form=new FormData();form.append('file',file);form.append('visibility','public');
    const result=await api.post('/files/upload',form);if(!active)return;
    const source='/api/files/public/'+result.key;if(!postImageKey(source))throw Error('图片上传结果无效，请重试');
    const url=await images.load(source);if(!active)return;
    quill.insertEmbed(insertAt,'image',source,'api');insertAt++;
    for(const node of quill.root.querySelectorAll('img'))if(node.dataset.source===source)node.src=url;
    quill.insertText(insertAt,'\n','api');insertAt++;
  }}catch(e){if(active)error.value=e.message;}
  finally{if(active){busy.value=false;emit('busy',false);quill.enable(!props.disabled);if(!props.disabled)quill.setSelection(Math.min(insertAt,quill.getLength()-1),0);}}
}
function pasteImages(event){
  const files=Array.from(event.clipboardData?.files||[]).filter(f=>f.type.startsWith('image/'));
  if(files.length){event.preventDefault();event.stopImmediatePropagation();insertAt=(quill.getSelection(true)||{index:quill.getLength()-1}).index;upload({target:{files,value:''}});}
}
onMounted(()=>{
  quill=new Quill(editor.value,{modules:{toolbar:{container:toolbar.value,handlers:{image:chooseImage}}},formats:['header','bold','italic','underline','strike','list','blockquote','image']});
  quill.root.setAttribute('role','textbox');quill.root.setAttribute('aria-label','笔记正文');quill.root.setAttribute('aria-multiline','true');quill.enable(!props.disabled);
  const Delta=Quill.import('delta');
  quill.clipboard.addMatcher('IMG',node=>{const src=node.getAttribute('data-source')||node.getAttribute('src');if(postImageKey(src))return new Delta().insert({image:src});error.value='粘贴的外部图片未导入，请单独上传配图';return new Delta();});
  if(props.modelValue)quill.clipboard.dangerouslyPasteHTML(cleanPostHtml(props.modelValue),'silent');else quill.setText(props.plainText,'silent');
  quill.on('text-change',changed);quill.root.addEventListener('paste',pasteImages,true);changed();
});
onBeforeUnmount(()=>{active=false;images.dispose();if(quill){quill.off('text-change',changed);quill.root.removeEventListener('paste',pasteImages,true);}});
watch(()=>props.disabled,value=>{if(quill)quill.enable(!value&&!busy.value);});
</script>
<style scoped>
.post-editor-body :deep(.ql-editor){max-height:60vh;overflow-y:auto}
.post-editor{border:1px solid var(--line);border-radius:6px;overflow:hidden;background:white;min-width:0}.post-editor-tools{border:0;border-bottom:1px solid var(--line);margin:0;padding:7px;display:flex;align-items:center;flex-wrap:wrap;gap:4px;min-width:0}.post-editor-tools button{width:36px;height:36px;min-height:36px;padding:0;display:grid;place-items:center}.post-editor-tools select{width:104px;min-height:36px;padding:4px 8px;margin:0}.post-editor-tools button.ql-active{background:var(--gcw-soft,#e7eddf);color:var(--gcw-action,#3b5436)}.post-image-picker{display:none}.post-editor-body{font-size:16px;line-height:1.8}.post-editor-body :deep(.ql-editor){min-height:330px;white-space:pre-wrap;overflow-wrap:anywhere;padding:18px}.post-editor-body :deep(img){max-width:100%;height:auto}.post-editor-body :deep(h1){font-size:24px;line-height:1.5;margin:16px 0 10px}.post-editor-body :deep(h2){font-size:20px;line-height:1.5;margin:14px 0 8px}.post-editor-body :deep(p){margin-bottom:12px}.post-editor-status{display:flex;justify-content:space-between;gap:8px;border-top:1px solid var(--line);padding:7px 12px;font-size:12px;color:#737b75}.post-editor .notice{margin:8px 12px}
</style>
