<template><div v-if="html" ref="body" class="post-rich-body" v-html="safeHtml"/><p v-else class="text">{{text}}</p><small v-if="error" role="alert">{{error}}</small></template>
<script setup>
import {ref,computed,watch,nextTick,onBeforeUnmount} from 'vue';import {cleanPostHtml,createPostImages} from '../post-rich-text';
const props=defineProps({html:String,text:String}),body=ref(null),error=ref(''),safeHtml=computed(()=>{
  const doc=new DOMParser().parseFromString(cleanPostHtml(props.html),'text/html');
  for(const img of doc.querySelectorAll('img')){img.dataset.source=img.getAttribute('src');img.removeAttribute('src');img.alt='笔记配图';}
  return doc.body.innerHTML;
});
const images=createPostImages();let sequence=0;
watch(()=>props.html,async()=>{
  const turn=++sequence;error.value='';await nextTick();
  await Promise.all(Array.from(body.value?.querySelectorAll('img')||[]).map(async node=>{const src=node.dataset.source;try{const url=await images.load(src);if(turn===sequence&&node.isConnected)node.src=url;}catch(e){if(turn===sequence)error.value=e.message;}}));
},{immediate:true,flush:'post'});
onBeforeUnmount(()=>{sequence++;images.dispose();});
</script>
<style scoped>
.post-rich-body{font-size:16px;line-height:1.8;overflow-wrap:anywhere}.post-rich-body :deep(p){margin:0 0 12px}.post-rich-body :deep(h1){font-size:24px;line-height:1.5;margin:18px 0 10px}.post-rich-body :deep(h2){font-size:20px;line-height:1.5;margin:16px 0 8px}.post-rich-body :deep(h3){font-size:18px;line-height:1.5;margin:14px 0 8px}.post-rich-body :deep(img){display:block;max-width:100%;height:auto;margin:12px 0}.post-rich-body :deep(ul),.post-rich-body :deep(ol){padding-left:24px;margin:8px 0}.post-rich-body :deep(li){margin:4px 0}
</style>
