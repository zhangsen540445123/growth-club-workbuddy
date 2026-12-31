<template>
  <section class="card vod-library" aria-label="视频导入与资源管理">
    <div class="row between vod-heading"><h2>{{ titles[mode] }}</h2><div class="vod-heading-actions"><button v-if="mode === 'tasks'" class="primary" :disabled="!config.bound || working" @click="openUpload()"><Upload :size="16" />上传本地视频</button><button :disabled="loading" title="刷新" aria-label="刷新" @click="load"><RefreshCw :size="18" /></button></div></div>
    <div class="vod-environment"><span class="tag">{{ config.environment === 'prod' ? '生产环境' : config.environment === 'test' ? '测试环境' : '未配置环境' }}</span><span v-if="config.bound">{{ config.workerEnabled ? '导入服务已启用' : '导入服务已暂停' }}</span><span v-else>{{ config.message }}</span><button v-if="config.enabled && !config.bound" :disabled="working" @click="initialize">核对并启用环境</button></div>
    <p v-if="error" role="alert" class="vod-error">{{ error }}</p><p v-if="notice" role="status" class="muted">{{notice}}</p>
    <template v-if="config.bound">
      <form v-if="mode === 'recordings'" class="vod-filters" @submit.prevent="page = 1; load()"><label>开始日期<input v-model="startDate" type="date" required /></label><label>结束日期<input v-model="endDate" type="date" required /></label><button class="primary" :disabled="loading" type="submit"><Search :size="16" />查询录像</button></form>
      <div class="vod-list" :aria-busy="loading">
        <article v-for="item in items" :key="item.id" :class="['vod-entry', { 'vod-recording-entry': mode === 'recordings' }]">
          <div class="vod-item-main"><h3>{{ item.name }}</h3><span v-if="item.state" class="tag">{{ labels[item.state] || item.state }}</span><small v-if="mode === 'recordings'">{{ dateText(item.startTime) }}</small><small v-else>{{ sizeText(item.size || item.expectedBytes) }}<template v-if="item.courseCount !== undefined"> · {{ item.courseCount }} 门关联课程</template></small><span v-if="mode !== 'recordings'" class="tag vod-source">{{ sourceLabel(item) }}</span></div>
          <template v-if="mode === 'tasks'"><progress v-if="item.state !== 'TRANSCODING'" :value="taskProgress(item).value" :max="taskProgress(item).max" aria-label="传输进度"/><p v-else class="vod-processing" role="status">正在转码并核验 MP4 / HLS 播放输出</p><div class="vod-task-detail"><small>{{ taskProgress(item).text }}</small><small v-if="!localSource(item)">{{ transcriptLabels[item.transcriptState] || 'TXT 待处理' }}{{ item.cleanedAt ? ' · 中转文件已清理' : '' }}</small><small v-else-if="item.cleanedAt">中转文件已清理</small></div><p v-if="item.errorMessage" class="vod-error">{{ item.errorMessage }}</p><p v-if="!localSource(item) && item.transcriptError" class="vod-error">{{ item.transcriptError }}</p></template>
          <p v-if="item.cleanupState && item.cleanupState!=='DONE'" role="status" :class="{'vod-error':item.cleanupState==='RETRY'}">{{item.cleanupError || '视频正在后台清理，完成后将移出列表。'}}</p><div class="vod-actions">
            <button v-if="mode === 'recordings'" :disabled="working" @click="showFiles(item)"><FolderOpen :size="16" />选择录制文件</button>
            <template v-if="mode === 'tasks'">
              <button v-if="activeStates.includes(item.state)" :disabled="working" @click="act(item, 'pause')"><Pause :size="16" />暂停</button>
              <button v-if="item.canUpload && ['WAITING_UPLOAD','PAUSED'].includes(item.state) && item.assetState !== 'CLOUD_DELETED'" :disabled="working" @click="openUpload(item)"><Upload :size="16" />继续上传</button>
              <button v-else-if="['PAUSED','FAILED'].includes(item.state) && item.canResume !== false && !item.cleanedAt && item.assetState !== 'CLOUD_DELETED'" :disabled="working" @click="act(item, 'resume')"><Play :size="16" />继续</button>
              <button v-if="localSource(item) && item.state === 'FAILED' && item.canResume === false" :disabled="working" @click="openUpload()"><Upload :size="16" />重新上传</button>
              <button v-if="!['READY','CANCELLED','DELETING'].includes(item.state) && item.assetState !== 'CLOUD_DELETED'" :disabled="working" @click="act(item, 'cancel')"><X :size="16" />取消</button>
              <button v-if="!localSource(item) && ['READY','FAILED'].includes(item.state) && item.transcriptState === 'FAILED'" :disabled="working" @click="act(item, 'retry-transcript')"><RefreshCw :size="16" />重试 TXT</button>
              <button v-if="item.state!=='DELETING'" :disabled="working" @click="remove(item)"><Trash2 :size="16"/>删除</button></template>
            <template v-if="mode === 'assets'">
              <button v-if="item.state === 'READY'" :disabled="working" @click="preview(item)"><Eye :size="16" />预览</button>
              <button v-if="item.state === 'READY'" @click="$emit('select', item)"><Link :size="16" />用于新课程</button>
              <button v-if="item.transcriptState === 'READY'" :disabled="working" @click="showTranscript(item)"><FileText :size="16" />内部 TXT</button>
              <button v-if="['READY','FAILED','CANCELLED','UNAVAILABLE','CLOUD_DELETED'].includes(item.state) && !item.cleanupState" :disabled="working" @click="remove(item)"><Trash2 :size="16" />删除</button>
            </template>
            <button v-if="item.cleanupState==='RETRY'" :disabled="working" @click="retryCleanup(item)"><RefreshCw :size="16"/>重试清理</button></div>
          <p v-if="mode === 'assets' && item.unavailableReason" class="vod-error" role="status">{{ item.unavailableReason }}</p>
        </article>
        <p v-if="!items.length && !loading" class="empty">{{ mode === 'recordings' ? '此时间范围内暂无可用录像' : mode === 'tasks' ? '暂无导入任务' : '暂无本环境的 VOD 视频资源' }}</p>
      </div>
      <div class="row vod-pages"><button :disabled="page <= 1 || loading" @click="page--; load()"><ChevronLeft :size="16" />上一页</button><span>{{ page }} / {{ Math.max(1, Math.ceil(total / 20)) }}</span><button :disabled="page * 20 >= total || loading" @click="page++; load()">下一页<ChevronRight :size="16" /></button></div>
    </template>
  </section>
  <ContentDeleteDialog v-if="deleting" :endpoint="'/admin/vod/'+(mode==='tasks'?'imports':'assets')+'/'+deleting.id" @close="deleting=null" @deleted="deleted"/><VodLocalUpload v-if="uploadOpen" :task="uploadTask" :max-bytes="config.maxUploadBytes || 2147483648" :environment="config.environment" @close="uploadOpen = false" @change="load" />
  <div v-if="selectedRecord" class="drawer-mask" @click.self="selectedRecord = null"><div class="drawer vod-drawer"><div class="row between vod-drawer-heading"><div><p class="vod-eyebrow">腾讯会议录制</p><h2>选择录制文件</h2></div><button class="vod-close" title="关闭" aria-label="关闭" @click="selectedRecord = null"><X :size="20" /></button></div><div class="vod-meeting-summary"><span class="vod-summary-icon"><FolderOpen :size="18" /></span><div><small>会议主题</small><strong>{{ selectedRecord.name }}</strong></div></div><p class="vod-drawer-hint">选择一个 MP4 录制文件，下载到服务器后将自动转入 VOD。</p><div class="vod-file-list"><article v-for="file in files" :key="file.id" class="vod-file-row"><div class="vod-file-info"><h3>{{ file.name }}</h3><div class="vod-file-meta"><span>文件 ID {{ file.id }}</span><span class="vod-transcript-tag">{{ file.hasTranscript ? '附带 TXT' : '暂无 TXT' }}</span><span class="vod-file-size">{{ recordingSizeText(file.size) }}</span></div></div><button class="primary vod-file-action" :disabled="working || !file.canImport" @click="importFile(file)"><Download :size="16" />下载录制文件</button></article></div><p v-if="!files.length" class="empty vod-empty">暂无可下载的 MP4 文件</p><p v-if="error" role="alert" class="vod-error">{{ error }}</p><p v-if="notice" role="status" class="muted">{{notice}}</p></div></div>
  <div v-if="previewItem || transcriptItem" class="drawer-mask" @click.self="closePreview"><div class="drawer"><div class="row between"><h2>{{ (previewItem || transcriptItem).name }}</h2><button title="关闭" aria-label="关闭" @click="closePreview"><X :size="20" /></button></div><template v-if="previewItem"><video ref="video" class="vod-video" :src="previewUrl" controls preload="metadata" @loadedmetadata="restorePreview" @error="previewError" /></template><template v-else><div class="row between"><span class="tag">仅授权团队可见</span><button @click="downloadTranscript"><Download :size="16" />下载 TXT</button></div><pre class="vod-transcript">{{ transcript }}</pre></template><p v-if="error" role="alert" class="vod-error">{{ error }}</p><p v-if="notice" role="status" class="muted">{{notice}}</p></div></div>
</template>

<script setup>
import { onMounted, onBeforeUnmount, ref, watch } from 'vue';
import { RefreshCw, Search, FolderOpen, Pause, Play, X, Eye, Link, FileText, Trash2, ChevronLeft, ChevronRight, Download, Upload } from '@lucide/vue';
import VodLocalUpload from './VodLocalUpload.vue';import ContentDeleteDialog from './ContentDeleteDialog.vue';
import { localSource, sourceLabel, taskProgress } from '../vod-task.mjs';
import api from '../api';
import { recordingSizeText } from '../recording-size.mjs';
const props = defineProps({ mode: { type: String, required: true } });
const emit = defineEmits(['select', 'imported']);
const titles = { recordings: '腾讯会议录像', tasks: '导入任务', assets: 'VOD 视频资源' };
const labels = { '1': '录制中', '2': '转码中', '3': '录制完成', QUEUED: '等待下载', DOWNLOADING: '下载到服务器', UPLOADING: '上传 VOD', TRANSCODING: '等待转码', READY: '已就绪', PAUSED: '已暂停', FAILED: '待处理', CANCELLED: '已取消', IMPORTING: '导入中', DELETING: '删除待完成' };
labels.WAITING_UPLOAD = '待上传到服务器'; labels.ASSEMBLING = '合并校验';
const transcriptLabels = { READY: 'TXT 已保存', FAILED: 'TXT 获取失败', ABSENT: '无 TXT', PENDING: 'TXT 待处理' };
labels.CLOUD_DELETED = '云端已删除'; labels.UNAVAILABLE = '视频暂不可用';
const activeStates = ['WAITING_UPLOAD', 'ASSEMBLING', 'QUEUED', 'DOWNLOADING', 'UPLOADING', 'TRANSCODING'];
const uploadOpen = ref(false), uploadTask = ref(null),deleting=ref(null),notice=ref('');
const config = ref({}), items = ref([]), page = ref(1), total = ref(0), error = ref(''), loading = ref(false), working = ref(false);
const dateFormat = new Intl.DateTimeFormat('en', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit' });
function beijingDate(daysAgo = 0) {
  const parts = dateFormat.formatToParts(new Date(Date.now() - daysAgo * 86400000));
  return ['year', 'month', 'day'].map(type => parts.find(part => part.type === type).value).join('-');
}
const startDate = ref(beijingDate(29)), endDate = ref(beijingDate());
const selectedRecord = ref(null), files = ref([]), previewItem = ref(null), previewUrl = ref(''), video = ref(null), transcriptItem = ref(null), transcript = ref('');
let disposed = false, epoch = 0, timer, previewTimer, previewEpoch = 0, resumeState, recovered = false;
const sizeText = value => value ? (value / 1024 / 1024).toFixed(1) + ' MiB' : '大小待查询';
const dateText = value => value ? new Date(value * 1000).toLocaleString('zh-CN') : '';
async function load() {
  clearTimeout(timer); const turn = ++epoch; loading.value = true; error.value = '';
  try {
    config.value = await api.get('/admin/vod/configuration'); if (disposed || turn !== epoch || !config.value.bound) return;
    const params = { page: page.value };
    if (props.mode === 'recordings') { params.start = Math.floor(new Date(startDate.value + 'T00:00:00+08:00').getTime() / 1000); params.end = Math.min(Math.floor(new Date(endDate.value + 'T23:59:59+08:00').getTime() / 1000), Math.floor(Date.now() / 1000)); }
    const result = await api.get('/admin/vod/' + (props.mode === 'tasks' ? 'imports' : props.mode), { params });
    if (disposed || turn !== epoch) return; items.value = result.items; total.value = result.total;
    if (items.value.some(x => activeStates.includes(x.state)||x.state==='DELETING') && !document.hidden) timer = setTimeout(load, 5000);
  } catch (e) { if (!disposed && turn === epoch) error.value = e.message; }
  finally { if (turn === epoch) loading.value = false; }
}
async function operation(fn) { if (working.value) return; working.value = true; error.value = ''; try { await fn(); } catch (e) { error.value = e.message; } finally { working.value = false; } }
const initialize = () => operation(async () => { await api.post('/admin/vod/initialize'); await load(); });
const showFiles = item => operation(async () => { files.value = await api.get('/admin/vod/recordings/' + item.id + '/files'); selectedRecord.value = item; });
const importFile = file => operation(async () => { await api.post('/admin/vod/imports', { recordId: selectedRecord.value.id, fileId: file.id }); selectedRecord.value = null; emit('imported'); });
const act = (item, action) => operation(async () => { await api.post('/admin/vod/imports/' + item.id + '/' + action, { version: item.version }); await load(); });
const openUpload = item => operation(async () => {
  let current = item || null;
  if (current?.state === 'PAUSED') current = await api.post('/admin/vod/imports/' + current.id + '/resume', { version: current.version });
  uploadTask.value = current; uploadOpen.value = true;
});
const remove = item => {deleting.value=item;}; const deleted = result => {deleting.value=null;notice.value=result.outcome==='REMOVE_TASK'?'任务记录已移除，视频此前已删除。':result.cleanupState==='PENDING'?'删除已受理，视频正在后台清理。':'任务记录已移除，关联视频保留。';load();}; const retryCleanup = item => operation(async()=>{await api.post('/admin/media/deletions/'+item.cleanupId+'/retry');await load();});
async function preview(item, renew = false) {
  if (document.hidden) return;
  const turn = ++previewEpoch; clearTimeout(previewTimer); error.value = '';
  if (renew && video.value) resumeState = { position: video.value.currentTime, rate: video.value.playbackRate, playing: !video.value.paused };
  else { resumeState = null; recovered = false; }
  try { const result = await api.post('/admin/vod/assets/' + item.id + '/playback'); if (disposed || document.hidden || turn !== previewEpoch) return; previewItem.value = item; previewUrl.value = result.url; const expires = Date.parse(result.expiresAt); if (Number.isFinite(expires)) previewTimer = setTimeout(() => preview(item, true), Math.max(1000, expires - Date.now() - 60000)); } catch (e) { if (!disposed && turn === previewEpoch) { if(e.code === 'vod_video_unavailable' || e.errorCode === 'vod_video_unavailable'){closePreview();load();} error.value = e.message; } }
}
function restorePreview() { if (!resumeState || !video.value) return; const r = resumeState; resumeState = null; video.value.currentTime = r.position; video.value.playbackRate = r.rate; if (r.playing) video.value.play().catch(() => {}); }
function previewError() { if (document.hidden || disposed) return; if (!recovered && previewItem.value) { recovered = true; preview(previewItem.value, true); } else error.value = '视频暂时无法播放，请稍后重试。'; }
function closePreview() { previewEpoch++; clearTimeout(previewTimer); previewItem.value = null; previewUrl.value = ''; transcriptItem.value = null; transcript.value = ''; }
const showTranscript = item => operation(async () => { const response = await fetch('/api/admin/vod/assets/' + item.id + '/transcript', { headers: { Authorization: 'Bearer ' + localStorage.getItem('gcw_admin_token') } }); if (!response.ok) throw new Error('内部资料暂不可用'); transcript.value = await response.text(); transcriptItem.value = item; });
function downloadTranscript() { const url = URL.createObjectURL(new Blob([transcript.value], { type: 'text/plain;charset=utf-8' })); const link = document.createElement('a'); link.href = url; link.download = '会议内部逐字稿.txt'; link.click(); setTimeout(() => URL.revokeObjectURL(url), 1000); }
function visibility() {
  clearTimeout(timer);
  if (document.hidden) { previewEpoch++; clearTimeout(previewTimer); video.value?.pause(); return; }
  load();
  if (previewItem.value) preview(previewItem.value, true);
}
watch(() => props.mode, () => { uploadOpen.value = false; page.value = 1; items.value = []; closePreview(); load(); });
onMounted(() => { load(); document.addEventListener('visibilitychange', visibility); });
onBeforeUnmount(() => { disposed = true; epoch++; clearTimeout(timer); closePreview(); document.removeEventListener('visibilitychange', visibility); });
</script>

<style scoped>
.vod-heading{gap:12px;flex-wrap:wrap}.vod-heading-actions{display:flex;align-items:center;gap:10px;flex-wrap:wrap}.vod-heading-actions button{white-space:nowrap;min-height:42px}.vod-source{font-size:12px;font-weight:400}.vod-processing{font-size:13px;color:var(--sage);margin:12px 0}
.vod-heading h2{margin:0}.vod-library button,.vod-actions{display:flex;align-items:center;gap:6px}.vod-environment{display:flex;align-items:center;gap:10px;flex-wrap:wrap;margin:16px 0;color:var(--sage);font-size:13px}.vod-filters{display:flex;align-items:end;gap:12px;flex-wrap:wrap;margin-bottom:16px}.vod-filters label{display:grid;gap:6px;margin:0}.vod-filters input{margin:0}.vod-entry{padding:16px 0;border-bottom:1px solid var(--line);min-width:0}.vod-item-main{display:flex;align-items:center;gap:10px;flex-wrap:wrap;min-width:0}.vod-entry h3{margin:0;font-size:16px;overflow-wrap:anywhere}.vod-entry small{color:var(--sage)}.vod-actions{margin-top:12px;flex-wrap:wrap}.vod-actions button{min-height:40px;white-space:nowrap}.vod-recording-entry{display:grid;grid-template-columns:minmax(0,1fr) auto;align-items:center;gap:16px;padding:18px 0}.vod-recording-entry .vod-item-main{gap:8px 10px}.vod-recording-entry .vod-item-main h3{flex:1 1 320px;min-width:0;font-size:17px;line-height:1.5}.vod-recording-entry .vod-item-main small{font-size:13px}.vod-recording-entry .vod-actions{margin:0;flex-wrap:nowrap}.vod-entry progress{display:block;width:100%;height:8px;margin:12px 0;accent-color:var(--ink)}.vod-task-detail{display:flex;gap:12px;justify-content:space-between;flex-wrap:wrap}.vod-pages{justify-content:center;margin-top:20px}.vod-error{color:var(--gcw-legacy-a12d2d,#a12d2d);font-size:14px;overflow-wrap:anywhere}.vod-video{width:100%;aspect-ratio:16/9;background:#111;margin-top:16px}.vod-transcript{white-space:pre-wrap;overflow-wrap:anywhere;max-height:70vh;overflow:auto;font-family:inherit;font-size:14px;line-height:1.8}.drawer>p,.drawer>h3{overflow-wrap:anywhere}.drawer{max-width:680px}.vod-drawer{width:min(720px,100%);padding:28px}.vod-drawer-heading{margin-bottom:20px}.vod-drawer-heading>div{min-width:0}.vod-drawer-heading h2{margin:0;font-size:21px}.vod-eyebrow{margin:0 0 3px;color:var(--sage);font-size:12px}.vod-close{display:grid;place-items:center;width:40px;height:40px;flex:none;padding:0}.vod-meeting-summary{display:flex;align-items:center;gap:12px;padding:14px;background:var(--soft);border:1px solid var(--line);border-radius:8px;min-width:0}.vod-summary-icon{display:grid;place-items:center;width:38px;height:38px;flex:none;border-radius:8px;background:var(--gcw-legacy-ffffff,#fff);color:var(--ink)}.vod-meeting-summary>div{display:grid;gap:2px;min-width:0}.vod-meeting-summary small{font-size:12px}.vod-meeting-summary strong{font-size:15px;line-height:1.5;overflow-wrap:anywhere}.vod-drawer-hint{margin:14px 0 6px;color:var(--sage);font-size:13px}.vod-file-row{display:grid;grid-template-columns:minmax(0,1fr) auto;align-items:center;gap:18px;padding:16px 0;border-bottom:1px solid var(--line);min-width:0}.vod-file-info{min-width:0}.vod-file-info h3{font-size:15px;line-height:1.5;overflow-wrap:anywhere}.vod-file-meta{display:flex;align-items:center;gap:8px;flex-wrap:wrap;margin-top:7px;color:var(--sage);font-size:12px}.vod-transcript-tag{padding:2px 7px;border-radius:5px;background:var(--soft);color:var(--ink)}.vod-file-action{min-height:42px;white-space:nowrap;justify-content:center}.vod-empty{padding:26px 12px}.vod-video{margin-top:16px}@media(max-width:767px){.vod-drawer{padding:20px 16px calc(24px + env(safe-area-inset-bottom))}.vod-drawer-heading h2{font-size:19px}.vod-meeting-summary{padding:12px}.vod-file-row{grid-template-columns:minmax(0,1fr);gap:12px;padding:14px 0}.vod-file-action{justify-self:start}.vod-recording-entry{grid-template-columns:minmax(0,1fr);gap:10px;padding:16px 0}.vod-recording-entry .vod-actions{margin:0}.vod-recording-entry .vod-item-main h3{flex-basis:100%}}@media(max-width:600px){.vod-filters{display:grid;grid-template-columns:1fr 1fr}.vod-filters label{min-width:0}.vod-filters button{grid-column:1/-1;justify-content:center}.vod-filters input{width:100%;min-width:0}.vod-actions button{flex:0 1 auto}.vod-item-main h3{flex-basis:100%}.vod-environment{align-items:flex-start}.vod-pages{gap:8px}.vod-pages button{padding:8px}}
</style>
