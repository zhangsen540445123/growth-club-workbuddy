<template>
  <div class="course-attachments">
    <div v-for="(file,index) in modelValue" :key="file.id" class="attachment-row"><Paperclip :size="16"/><span>{{file.name}}</span><button type="button" :disabled="disabled||busy" title="移除附件" aria-label="移除附件" @click="remove(index)"><X :size="16"/></button></div>
    <label class="attachment-upload"><Upload :size="16"/><span>{{busy?'上传中...':'上传附件'}}</span><input type="file" multiple accept=".jpg,.jpeg,.png,.gif,.webp,.doc,.docx,.pdf,.ppt,.pptx" :disabled="disabled||busy||modelValue.length>=20" @change="upload"/></label>
    <p v-if="error" role="alert" class="notice">{{error}}</p>
  </div>
</template>
<script setup>
import {ref} from 'vue';import {Paperclip,Upload,X} from '@lucide/vue';import api from '../api';
const props=defineProps({modelValue:{type:Array,default:()=>[]},disabled:Boolean}),emit=defineEmits(['update:modelValue','busy']);
const busy=ref(false),error=ref('');
function remove(index){emit('update:modelValue',props.modelValue.filter((_,i)=>i!==index));}
async function upload(event){
  if(busy.value||props.disabled)return;const selected=Array.from(event.target.files||[]);error.value='';
  if(selected.length+props.modelValue.length>20){error.value='每门课最多 20 个附件';event.target.value='';return;}
  busy.value=true;emit('busy',true);let files=[...props.modelValue];
  try{for(const file of selected){if(file.size>20*1024*1024)throw Error(file.name+' 超过 20 MB');const body=new FormData();body.append('file',file);const result=await api.post('/admin/course-attachments',body);files=[...files,result];emit('update:modelValue',files);}}
  catch(e){error.value=e.message;}finally{busy.value=false;emit('busy',false);event.target.value='';}
}
</script>
<style scoped>
.attachment-row{display:flex;align-items:center;gap:8px;padding:6px 0;border-bottom:1px solid var(--line)}.attachment-row span{flex:1;min-width:0;overflow-wrap:anywhere}.attachment-row button{display:grid;place-items:center;width:34px;height:34px;padding:0}.attachment-upload{display:inline-flex;align-items:center;position:relative;gap:7px;min-height:40px;padding:8px 12px;border:1px solid var(--line);border-radius:6px;cursor:pointer;margin-top:8px}.attachment-upload input{position:absolute;inset:0;opacity:0;width:100%;cursor:pointer;margin:0}
</style>
