<template>
  <div class="assignment-editor">
    <div ref="toolbar" class="editor-tools" role="toolbar" aria-label="作业排版">
      <button type="button" class="ql-bold" title="加粗" aria-label="加粗"><Bold :size="17"/></button>
      <button type="button" class="ql-italic" title="斜体" aria-label="斜体"><Italic :size="17"/></button>
      <button type="button" class="ql-underline" title="下划线" aria-label="下划线"><Underline :size="17"/></button>
      <button type="button" class="ql-list" value="bullet" title="项目列表" aria-label="项目列表"><List :size="17"/></button>
      <button type="button" class="ql-list" value="ordered" title="编号列表" aria-label="编号列表"><ListOrdered :size="17"/></button>
      <button type="button" class="ql-clean" title="清除格式" aria-label="清除格式"><RemoveFormatting :size="17"/></button>
    </div>
    <div ref="editor" class="editor-body"/>
  </div>
</template>
<script setup>
import {ref,onMounted,onBeforeUnmount} from 'vue';
import Quill from 'quill';
import 'quill/dist/quill.core.css';
import {Bold,Italic,Underline,List,ListOrdered,RemoveFormatting} from '@lucide/vue';
const props=defineProps({modelValue:{type:String,default:''},plainText:{type:String,default:''}}),emit=defineEmits(['update:modelValue']);
const editor=ref(null),toolbar=ref(null);let quill;
const changed=()=>emit('update:modelValue',quill.getSemanticHTML());
onMounted(()=>{
  quill=new Quill(editor.value,{modules:{toolbar:toolbar.value},formats:['bold','italic','underline','strike','list','header','blockquote'],placeholder:''});
  if(props.modelValue)quill.clipboard.dangerouslyPasteHTML(props.modelValue,'silent');else quill.setText(props.plainText,'silent');
  quill.on('text-change',changed);
});
onBeforeUnmount(()=>{if(quill)quill.off('text-change',changed);});
</script>
<style scoped>
.assignment-editor{border:1px solid var(--line);border-radius:6px;overflow:hidden;background:white}.editor-tools{display:flex;gap:4px;padding:6px;border-bottom:1px solid var(--line);flex-wrap:wrap}.editor-tools button{width:36px;height:36px;min-height:36px;padding:0;display:grid;place-items:center}.editor-tools button.ql-active{background:#e5eee7;color:#23553c}.editor-body{min-height:190px;font-size:15px;line-height:1.75}.editor-body :deep(.ql-editor){min-height:190px;overflow-wrap:anywhere;white-space:pre-wrap}
</style>
