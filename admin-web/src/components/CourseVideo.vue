<template>
  <fieldset class="video-source">
    <legend>{{ label }}</legend>
    <div v-if="!previewOnly" class="source-options" role="radiogroup" aria-label="视频来源">
      <label v-if="endpoint === '/admin/media'"><input v-model="source" type="radio" value="NONE" /> 暂不关联</label>
      <label><input v-model="source" type="radio" value="EXTERNAL" /> 视频链接</label>
      <label><input v-model="source" type="radio" value="UPLOAD" /> 上传视频</label>
      <label v-if="endpoint === '/admin/media'"><input v-model="source" type="radio" value="VOD" /> VOD 视频</label>
    </div>
    <template v-if="previewOnly"><button type="button" class="preview-button" @click="source==='UPLOAD'?previewAsset(assetId):previewExternal()"><Eye :size="16"/>预览保存的视频</button></template>
    <template v-else-if="source === 'EXTERNAL'">
      <label for="course-video-url">HTTPS 视频链接</label>
      <input id="course-video-url" v-model="url" type="url" placeholder="https://..." />
      <button v-if="url" type="button" class="preview-button" @click="previewExternal"><Eye :size="16" />预览</button>
    </template>
    <template v-else-if="source === 'VOD'">
      <label for="course-vod-asset">已就绪的 VOD 视频</label>
      <div class="asset-select"><select id="course-vod-asset" v-model="vodAssetId"><option value="">请选择视频</option><option v-if="vodAssetId && !vodAssets.some(a => a.id === vodAssetId)" :value="vodAssetId" :disabled="selectedUnavailable">{{ selectedUnavailable ? '当前课程视频（暂不可用）' : '当前课程 VOD 视频' }}</option><option v-for="asset in vodAssets" :key="asset.id" :value="asset.id">{{ asset.name }}</option></select><button v-if="vodAssetId && !selectedUnavailable" type="button" title="预览 VOD 视频" aria-label="预览 VOD 视频" @click="previewAsset(vodAssetId)"><Eye :size="18" /></button><button type="button" title="刷新 VOD 视频" aria-label="刷新 VOD 视频" @click="loadVod"><RefreshCw :size="18" /></button></div>
      <p v-if="selectedUnavailable" role="status" class="upload-error">{{ initialUnavailableReason || '当前视频暂不可用，请选择已就绪的视频替换。' }}</p>
      <label class="download-setting"><input v-model="vodDownloadAllowed" type="checkbox" />允许会员下载此课程视频</label>
    </template>
    <template v-else-if="source === 'UPLOAD'">
      <label for="course-video-file">MP4 文件</label>
      <input id="course-video-file" type="file" accept="video/mp4,.mp4" :disabled="hashing || running" @change="selectFile" />
      <p v-if="hashing" role="status">正在校验文件 {{ Math.round(hashProgress * 100) }}%</p>
      <template v-if="session">
        <p class="upload-name">{{ session.name }}</p>
        <progress :value="uploadedBytes" :max="session.size" :aria-label="'上传进度 ' + uploadPercent + '%'" />
        <div class="row between upload-status"><small>{{ stateLabel }} · {{ uploadPercent }}%</small><small>{{ sizeText(session.size) }}</small></div>
        <div class="row upload-actions">
          <button v-if="running" type="button" title="暂停上传" @click="pause"><Pause :size="16" />暂停</button>
          <button v-else-if="session.state === 'UPLOADING'" type="button" :disabled="!selectedFile || hashing" @click="resume"><Play :size="16" />{{ paused ? '继续上传' : '开始上传' }}</button>
          <button v-if="session.state === 'UPLOADING'" type="button" @click="cancel"><X :size="16" />取消任务</button>
          <button v-if="session.state === 'READY'" type="button" @click="previewAsset(session.assetId)"><Eye :size="16" />预览</button>
        </div>
      </template>
      <label for="course-video-resume">未完成任务</label>
      <select id="course-video-resume" :value="session?.id || ''" :disabled="running || hashing" @change="chooseSession($event.target.value)">
        <option value="">选择任务后重新选择原文件</option>
        <option v-for="task in unfinished" :key="task.id" :value="task.id">{{ task.name }} · {{ labels[task.state] || task.state }}</option>
      </select>
      <label for="course-video-asset">已完成的视频</label>
      <div class="asset-select">
        <select id="course-video-asset" v-model="assetId">
          <option value="">暂不选择</option>
          <option v-if="assetId && !assets.some(a => a.id === assetId)" :value="assetId">当前课程视频</option>
          <option v-for="asset in assets" :key="asset.id" :value="asset.id">{{ asset.name }} · {{ sizeText(asset.size) }}</option>
        </select>
        <button v-if="assetId" type="button" title="预览所选视频" aria-label="预览所选视频" @click="previewAsset(assetId)"><Eye :size="18" /></button>
        <button type="button" title="刷新视频和任务" aria-label="刷新视频和任务" @click="load"><RefreshCw :size="18" /></button>
        <button v-if="assetId && endpoint === '/admin/media'" type="button" title="删除所选服务器视频" aria-label="删除所选服务器视频" @click="deleting = assetId"><Trash2 :size="18" /></button>
      </div>
    </template>
    <p v-if="error" role="alert" class="upload-error">{{ error }}</p>
    <div v-if="previewUrl" class="media-preview">
      <div class="row between"><span>视频预览</span><button type="button" title="关闭预览" aria-label="关闭预览" @click="closePreview"><X :size="18" /></button></div>
      <video ref="previewVideo" :src="previewUrl" controls preload="metadata" @loadedmetadata="restorePreview" @error="previewError" />
    </div>
  </fieldset>
  <ContentDeleteDialog v-if="deleting" :endpoint="'/admin/media/assets/'+deleting" @close="deleting=''" @deleted="deletedAsset"/>
</template>

<script setup>
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue';
import { Eye, Pause, Play, RefreshCw, Trash2, X } from '@lucide/vue';
import ContentDeleteDialog from './ContentDeleteDialog.vue';
import api from '../api';
import { auth } from '../auth';
import { hashFile, UploadRunner } from '../media/uploads';
const props = defineProps({ modelValue: { type: Object, required: true }, basePath: {type:String,default:'/admin/media'}, label: {type:String,default:'课程视频'}, previewOnly: {type:Boolean,default:false} });
const endpoint = props.basePath;
const emit = defineEmits(['update:modelValue']);
const source = ref(props.modelValue.sourceType || 'EXTERNAL');
const url = ref(props.modelValue.url || '');
const assetId = ref(props.modelValue.mediaAssetId || '');
const vodAssetId = ref(props.modelValue.vodAssetId || ''), vodAssets = ref([]), vodDownloadAllowed = ref(!!props.modelValue.vodDownloadAllowed);
const initialUnavailableReason = props.modelValue.videoUnavailableReason || '';
const vodLoaded = ref(false);
const selectedUnavailable = computed(() => !!vodAssetId.value && vodLoaded.value && !vodAssets.value.some(a => a.id === vodAssetId.value));
const assets = ref([]), tasks = ref([]), session = ref(null), selectedFile = ref(null);
const deleting=ref('');
function deletedAsset(){if(session.value?.assetId===deleting.value){session.value=null;remember('');}deleting.value='';assetId.value='';closePreview();load();}
const hashing = ref(false), hashProgress = ref(0), running = ref(false), paused = ref(false), error = ref(''), previewUrl = ref('');
const labels = { UPLOADING: '待上传', QUEUED: '等待处理', PROCESSING: '正在合并校验', READY: '已就绪', FAILED: '处理失败', CANCELLED: '已取消', EXPIRED: '已过期', INVALIDATED: '任务已作废' };
const previewVideo = ref(null);
const storageKey = 'gcw_media_' + String(auth.admin?.id || '') + '_' + (endpoint.includes('/qa/') ? 'qa_' : '');
let runner, hashTask, timer, previewTimer, previewResume, disposed = false, generation = 0, uploadEpoch = 0, previewEpoch = 0, previewAssetId = '', previewRecovered = false;
watch([source, url, assetId, vodAssetId, vodDownloadAllowed], () => {
  emit('update:modelValue', { sourceType: source.value, url: source.value === 'EXTERNAL' ? url.value.trim() : '', mediaAssetId: source.value === 'UPLOAD' ? assetId.value || null : null, vodAssetId: source.value === 'VOD' ? vodAssetId.value || null : null, vodDownloadAllowed: source.value === 'VOD' && vodDownloadAllowed.value });
});
async function loadVod(){if(endpoint !== '/admin/media')return;try{let page=1,result,list=[];do{result=await api.get('/admin/vod/assets',{params:{ready:true,page}});list.push(...result.items);page++;}while(list.length<result.total && page<=50);if(!disposed){vodAssets.value=list;vodLoaded.value=true;}}catch(e){if(!disposed)error.value=e.message;}}
const unfinished = computed(() => tasks.value.filter(task => ['UPLOADING', 'QUEUED', 'PROCESSING'].includes(task.state)));
const uploadedBytes = computed(() => session.value?.uploadedBytes ?? session.value?.parts?.reduce((n, part) => n + part.size, 0) ?? 0);
const uploadPercent = computed(() => session.value ? Math.min(100, Math.floor(uploadedBytes.value / session.value.size * 100)) : 0);
const stateLabel = computed(() => paused.value && session.value?.state === 'UPLOADING' ? '已暂停' : running.value ? '正在上传' : labels[session.value?.state] || '');
function sizeText(size) { return (size / 1024 / 1024).toFixed(1) + ' MiB'; }
function remember(id) { try { id ? localStorage.setItem(storageKey + 'session', id) : localStorage.removeItem(storageKey + 'session'); } catch {} }
async function load() {
  try {
    const [resourceList, taskList] = await Promise.all([api.get(endpoint + '/assets'), api.get(endpoint + '/uploads')]);
    if (disposed) return;
    assets.value = resourceList; tasks.value = taskList;
    if (!session.value) {
      let stored; try { stored = localStorage.getItem(storageKey + 'session'); } catch {}
      const task = taskList.find(t => t.id === stored);
      if (task) { session.value = task; paused.value = true; poll(); }
    }
  } catch (e) { if (!disposed) error.value = e.message; }
}
async function chooseSession(id) {
  generation++; pause(); selectedFile.value = null; error.value = ''; clearTimeout(timer);
  session.value = tasks.value.find(task => task.id === id) || null; remember(id);
  if (session.value) poll();
}
async function selectFile(event) {
  const file = event.target.files[0]; event.target.value = ''; if (!file) return;
  if (!file.name.toLowerCase().endsWith('.mp4')) { error.value = '请选择 MP4 文件。'; return; }
  const turn = ++generation; pause(); error.value = ''; hashing.value = true; hashProgress.value = 0; selectedFile.value = null;
  hashTask?.cancel(); hashTask = hashFile(file, progress => { if (turn === generation) hashProgress.value = progress; });
  try {
    const digest = await hashTask.promise; if (turn !== generation || disposed) return;
    if (session.value && session.value.state === 'UPLOADING') {
      if (session.value.size !== file.size || session.value.sha256 !== digest) throw new Error('所选文件与上传任务不一致，请选择原文件，或取消当前任务后新建。');
    } else {
      let pending; try { pending = JSON.parse(localStorage.getItem(storageKey + 'create') || 'null'); } catch {}
      const requestKey = pending?.sha256 === digest && pending?.size === file.size ? pending.requestKey : crypto.randomUUID();
      try { localStorage.setItem(storageKey + 'create', JSON.stringify({ sha256: digest, size: file.size, requestKey })); } catch {}
      session.value = await api.post(endpoint + '/uploads', { name: file.name, size: file.size, sha256: digest, requestKey });
      try { localStorage.removeItem(storageKey + 'create'); } catch {}
      if (turn !== generation || disposed) return;
      remember(session.value.id);
    }
    selectedFile.value = file; hashing.value = false; resume();
  } catch (e) { if (!disposed && turn === generation) error.value = e.message; }
  finally { if (turn === generation) hashing.value = false; }
}
function pause() { uploadEpoch++; runner?.pause(); running.value = false; paused.value = true; }
function resume() {
  if (!selectedFile.value || !session.value || running.value) return;
  error.value = ''; paused.value = false; running.value = true;
  const turn = ++uploadEpoch;
  runner = new UploadRunner(session.value, selectedFile.value, state => {
    if (disposed || turn !== uploadEpoch || session.value?.id !== state.id) return;
    session.value = state;
    if (state.state !== 'UPLOADING') { running.value = false; poll(); }
  }, e => { if (!disposed && turn === uploadEpoch) { running.value = false; paused.value = true; error.value = e.message; } }, endpoint);
  runner.run();
}
async function cancel() {
  const id = session.value?.id; generation++; pause();
  try { if (id) await api.post(endpoint + '/uploads/' + id + '/cancel'); session.value = null; selectedFile.value = null; remember(''); await load(); } catch (e) { error.value = e.message; }
}
function poll() {
  clearTimeout(timer); if (disposed || !session.value || running.value) return;
  if (session.value.state === 'READY') { assetId.value = session.value.assetId; remember(''); load(); return; }
  if (['FAILED', 'EXPIRED', 'INVALIDATED'].includes(session.value.state)) { error.value = session.value.errorMessage || labels[session.value.state]; return; }
  if (!['QUEUED', 'PROCESSING'].includes(session.value.state)) return;
  timer = setTimeout(async () => {
    const id = session.value?.id;
    try {
      const state = await api.get(endpoint + '/uploads/' + id);
      if (disposed || id !== session.value?.id) return; session.value = state;
      if (state.state === 'READY') { assetId.value = state.assetId; remember(''); await load(); }
      else if (['FAILED', 'EXPIRED', 'INVALIDATED'].includes(state.state)) error.value = state.errorMessage || labels[state.state];
      else poll();
    } catch (e) { if (!disposed) { error.value = e.message; poll(); } }
  }, 1500);
}
function previewExternal() {
  try { const value = new URL(url.value); if (value.protocol !== 'https:') throw new Error(); closePreview(); previewUrl.value = value.href; }
  catch { error.value = '请输入可直接播放的 HTTPS 视频地址。'; }
}
async function previewAsset(id, recovering = false) {
  if (document.hidden) return;
  const turn = ++previewEpoch; clearTimeout(previewTimer);
  if (recovering && previewVideo.value) previewResume = { position: previewVideo.value.currentTime, playing: !previewVideo.value.paused, rate: previewVideo.value.playbackRate };
  else previewResume = null;
  try {
    const descriptor = await api.post((source.value === 'VOD' ? '/admin/vod' : endpoint) + '/assets/' + id + '/playback');
    if (disposed || document.hidden || turn !== previewEpoch) return;
    previewAssetId = id; if (!recovering) previewRecovered = false; previewUrl.value = descriptor.url;
    const expires = Date.parse(descriptor.expiresAt);
    if (Number.isFinite(expires)) previewTimer = setTimeout(() => previewAsset(id, true), Math.max(1000, expires - Date.now() - 60000));
  } catch (e) { if (!disposed && turn === previewEpoch) { if(e.code === 'vod_video_unavailable' || e.errorCode === 'vod_video_unavailable'){closePreview();loadVod();} error.value = e.message; } }
}
function restorePreview() {
  if (!previewResume || !previewVideo.value) return;
  const resume = previewResume; previewResume = null; previewVideo.value.currentTime = resume.position; previewVideo.value.playbackRate = resume.rate;
  if (resume.playing) previewVideo.value.play().catch(() => {});
}
function closePreview() { previewEpoch++; clearTimeout(previewTimer); previewAssetId = ''; previewUrl.value = ''; previewResume = null; }
function previewError() {
  if (document.hidden || disposed) return;
  if (previewAssetId && !previewRecovered) { previewRecovered = true; previewAsset(previewAssetId, true); }
  else error.value = '视频暂时无法播放，请检查视频内容或链接。';
}
function visibility() {
  if (document.hidden) { previewEpoch++; clearTimeout(previewTimer); previewVideo.value?.pause(); return; }
  if (previewAssetId) previewAsset(previewAssetId, true);
}
onMounted(()=>{if(!props.previewOnly)load();});
watch(source, () => {closePreview();if(source.value === 'VOD')loadVod();});
onMounted(()=>{if(source.value === 'VOD')loadVod();document.addEventListener('visibilitychange', visibility);});
onBeforeUnmount(() => { disposed = true; generation++; pause(); hashTask?.cancel(); clearTimeout(timer); closePreview(); document.removeEventListener('visibilitychange', visibility); });
</script>

<style scoped>
.download-setting{display:flex;align-items:center;gap:8px;margin-top:12px}.download-setting input{width:16px;height:16px;flex:none;margin:0}
.video-source{border:0;margin:16px 0;padding:0;min-width:0}.video-source legend{font-weight:700;margin-bottom:8px}.source-options{display:flex;gap:20px;flex-wrap:wrap}.source-options label{display:flex;align-items:center;gap:6px;margin:0}.source-options input{width:16px;height:16px;margin:0}.preview-button,.upload-actions button,.asset-select button{display:inline-flex;align-items:center;justify-content:center;gap:6px}.preview-button{margin-top:8px}.upload-name{overflow-wrap:anywhere;margin:12px 0 6px}.video-source progress{width:100%;height:12px;accent-color:var(--green)}.upload-status{margin-top:4px}.upload-actions{margin-top:10px;flex-wrap:wrap}.upload-error{color:var(--gcw-legacy-a12d2d, #a12d2d);overflow-wrap:anywhere}.asset-select{display:flex;gap:8px;min-width:0}.asset-select select{flex:1;min-width:0}.asset-select button{padding:8px;flex:none}.media-preview{margin-top:12px}.media-preview video{display:block;width:100%;aspect-ratio:16/9;max-height:320px;background:#111;margin-top:8px}.media-preview .row button{padding:6px;display:flex;align-items:center}.video-source p{font-size:14px}.video-source small{font-size:12px}
</style>
