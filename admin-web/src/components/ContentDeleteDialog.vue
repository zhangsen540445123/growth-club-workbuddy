<template>
  <div class="drawer-mask" @click.self="!working && $emit('close')">
    <section class="drawer delete-dialog" role="dialog" aria-modal="true" aria-labelledby="delete-title">
      <div class="row between"><h2 id="delete-title">确认删除</h2><button type="button" title="关闭" aria-label="关闭" :disabled="working" @click="$emit('close')"><X :size="20" /></button></div>
      <p v-if="loading" role="status">正在核对关联记录…</p>
      <template v-else-if="preview">
        <h3 class="delete-name">{{ preview.title }}</h3>
        <p v-if="preview.kind === 'course'">课程将从列表移除并停止访问。历史作业、团队点评、学习记录和成长值保留。</p>
        <p v-else-if="preview.kind === 'task'">此任务将从导入任务列表移除。</p>
        <p v-if="preview.kind === 'course'" class="muted">{{ preview.history.assignments }} 份历史作业 · {{ preview.history.learningRecords }} 条已学记录</p>
        <template v-if="preview.outcome === 'KEEP_VIDEO'">
          <p>视频仍被 {{ preview.courses.length }} 门课程<span v-if="preview.otherReferences">及 {{ preview.otherReferences }} 份答疑资料</span>使用，视频将保留。</p>
          <ul v-if="preview.courses.length" class="delete-references"><li v-for="course in preview.courses" :key="course.id">{{ course.title }} · {{ course.published ? '已发布' : '草稿' }}</li></ul>
        </template>
        <p v-else-if="preview.outcome === 'DELETE_VIDEO'">关联视频无人使用，将一并删除{{ preview.sourceType === 'VOD' ? '云端视频、服务器中转视频及分片' : '服务器视频' }}。内部 TXT 保留，视频删除后无法恢复。</p>
        <p v-else-if="preview.outcome === 'REMOVE_TASK'">视频已删除，本次仅移除导入任务记录，内部 TXT 保留。</p>
        <p v-else-if="preview.sourceType === 'EXTERNAL'">外部视频链接将解除关联，外站视频文件保留。</p>
        <p v-if="!preview.canDelete" role="alert" class="delete-error">请先解除课程或答疑资料关联，再删除视频资源。</p>
        <p v-if="preview.deleted" role="status">此记录已删除。</p>
      </template>
      <p v-if="error" class="delete-error" role="alert">{{ error }}</p>
      <div class="row delete-actions"><button :disabled="working" @click="$emit('close')">取消</button><button v-if="error && !preview" :disabled="loading" @click="load"><RefreshCw :size="16" />重新核对</button><button class="primary" :disabled="working || loading || !preview?.canDelete || preview?.deleted" @click="remove"><Trash2 :size="16" />{{ working ? '处理中…' : '确认删除' }}</button></div>
    </section>
  </div>
</template>
<script setup>
import { onMounted, onBeforeUnmount, ref } from 'vue';
import { RefreshCw, Trash2, X } from '@lucide/vue';
import api from '../api';
const props=defineProps({ endpoint:{type:String,required:true} });
const emit=defineEmits(['close','deleted']);
const preview=ref(null),loading=ref(false),working=ref(false),error=ref('');
let disposed=false;
async function load(){loading.value=true;try{const p=await api.get(props.endpoint+'/delete-preview');if(!disposed)preview.value=p;}catch(e){if(!disposed)error.value=e.message;}finally{if(!disposed)loading.value=false;}}
async function remove(){
  if(working.value||!preview.value?.canDelete)return;
  working.value=true;error.value='';
  try{const result=await api.delete(props.endpoint,{data:{version:preview.value.version}});if(!disposed)emit('deleted',result);}
  catch(e){if(!disposed){error.value=e.message;if(e.code==='delete_preview_changed'){preview.value=null;await load();}}}
  finally{if(!disposed)working.value=false;}
}
onMounted(load);onBeforeUnmount(()=>{disposed=true;});
</script>
<style scoped>
.delete-dialog{width:min(100%,520px)}.delete-name{font-size:18px;overflow-wrap:anywhere;margin-top:24px}.delete-dialog p{line-height:1.7;overflow-wrap:anywhere}.delete-actions{justify-content:flex-end;gap:10px;flex-wrap:wrap;margin-top:24px}.delete-actions button{display:inline-flex;align-items:center;justify-content:center;gap:6px;min-height:44px}.delete-references{padding-left:20px;max-height:180px;overflow:auto;overflow-wrap:anywhere;line-height:1.8}.delete-error{color:var(--gcw-legacy-a12d2d,#a12d2d)}
</style>
