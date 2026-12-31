<template>
  <section class="cleanup-list" aria-label="视频清理记录">
    <div class="row between"><h3>视频清理记录</h3><button title="刷新清理记录" aria-label="刷新清理记录" :disabled="loading" @click="load"><RefreshCw :size="18"/></button></div>
    <p v-if="error" role="alert">{{error}}</p>
    <article v-for="item in items" :key="item.id" class="cleanup-row"><div><strong>{{item.name}}</strong><p class="muted">{{labels[item.state] || item.state}}<span v-if="item.errorMessage"> · {{item.errorMessage}}</span></p></div><button v-if="item.sourceType==='VOD' && item.transcriptState==='READY'" :disabled="loading" @click="downloadTxt(item)"><Download :size="16"/>内部 TXT</button><button v-if="['RETRY','PAUSED'].includes(item.state)" :disabled="loading" @click="retry(item)"><RefreshCw :size="16"/>{{item.state==='PAUSED'?'核对后继续清理':'重试清理'}}</button></article>
    <p v-if="!loading&&!items.length" class="muted">暂无清理记录</p>
  </section>
</template>
<script setup>
import {onMounted,onBeforeUnmount,ref} from 'vue';import {Download,RefreshCw} from '@lucide/vue';import api from '../api';
const items=ref([]),error=ref(''),loading=ref(false),labels={PENDING:'正在等待清理',RETRY:'清理失败，等待重试',PAUSED:'恢复后已暂停',DONE:'清理完成'};
let disposed=false;
async function load(){loading.value=true;try{const rows=await api.get('/admin/media/deletions');if(!disposed){items.value=rows;error.value='';}}catch(e){if(!disposed)error.value=e.message;}finally{if(!disposed)loading.value=false;}}
async function retry(item){if(loading.value)return;if(item.state==='PAUSED'&&!confirm('已核对恢复后的数据，确认继续删除“'+item.name+'”的视频文件？'))return;loading.value=true;try{await api.post('/admin/media/deletions/'+item.id+'/retry');if(!disposed)await load();}catch(e){if(!disposed)error.value=e.message;}finally{if(!disposed)loading.value=false;}}
async function downloadTxt(item){if(loading.value)return;loading.value=true;try{const response=await fetch('/api/admin/vod/assets/'+encodeURIComponent(item.resourceId)+'/transcript',{headers:{Authorization:'Bearer '+localStorage.getItem('gcw_admin_token')}});if(!response.ok)throw new Error('内部资料暂不可用');const blob=await response.blob();if(disposed)return;const url=URL.createObjectURL(blob),link=document.createElement('a');link.href=url;link.download='会议内部逐字稿.txt';link.click();setTimeout(()=>URL.revokeObjectURL(url),1000);}catch(e){if(!disposed)error.value=e.message;}finally{if(!disposed)loading.value=false;}}
onMounted(load);onBeforeUnmount(()=>{disposed=true;});
</script>
<style scoped>
.cleanup-list{margin-top:20px}.cleanup-row{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:14px 0;border-bottom:1px solid var(--line);flex-wrap:wrap}.cleanup-row>div{flex:1;min-width:160px;overflow-wrap:anywhere}.cleanup-row p{margin-bottom:0;line-height:1.7}.cleanup-row button{display:inline-flex;align-items:center;gap:6px;min-height:44px;white-space:nowrap}
</style>
