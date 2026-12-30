<template>
  <div class="drawer-mask" @click.self="close">
    <div class="drawer vod-local-drawer" role="dialog" aria-modal="true" aria-labelledby="vod-upload-title">
      <div class="row between local-heading"><h2 id="vod-upload-title">{{ task ? '继续上传本地视频' : '上传本地视频' }}</h2><button type="button" class="local-close" title="关闭" aria-label="关闭上传" @click="close"><X :size="20" /></button></div>
      <label for="vod-local-file">MP4 视频</label>
      <input id="vod-local-file" type="file" accept="video/mp4,.mp4" :disabled="hashing || running || loading || !!session && session.state !== 'UPLOADING'" @change="selectFile" />
      <p class="local-hint">最大 {{ sizeText(maxBytes) }}，H.264 视频、AAC 音频或无音轨。</p>
      <p v-if="hashing" role="status">正在校验文件 {{ Math.round(hashProgress * 100) }}%</p>
      <div v-if="session" class="local-session">
        <strong class="local-name">{{ session.name }}</strong>
        <div class="row between local-meta"><span>{{ stateLabel }}</span><span>{{ sizeText(session.size) }}</span></div>
        <progress :value="uploadedBytes" :max="session.size" :aria-label="'上传到服务器 ' + uploadPercent + '%'" />
        <div class="local-actions">
          <button v-if="running" type="button" @click="pause"><Pause :size="16" />暂停</button>
          <button v-else-if="session.state === 'UPLOADING'" type="button" class="primary" :disabled="!selectedFile || hashing" @click="resume"><Play :size="16" />继续上传</button>
          <button v-if="session.state === 'UPLOADING'" type="button" :disabled="cancelling" @click="cancel"><X :size="16" />取消任务</button>
        </div>
        <p v-if="session.state === 'UPLOADING' && !selectedFile && !hashing" class="local-hint">重新选择原文件后继续上传，已保存的分片会保留。</p>
        <p v-else-if="['QUEUED', 'PROCESSING', 'READY'].includes(session.state)" class="local-hint" role="status">文件已上传，服务器将继续处理，可在导入任务中查看进展。</p>
      </div>
      <p v-if="error" class="local-error" role="alert">{{ error }}</p>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue';
import { X, Pause, Play } from '@lucide/vue';
import api from '../api';
import { auth } from '../auth';
import { hashFile, UploadRunner } from '../media/uploads';
import { percent } from '../vod-task.mjs';
const props = defineProps({ task: { type: Object, default: null }, maxBytes: { type: Number, required: true }, environment: { type: String, required: true } });
const emit = defineEmits(['close', 'change']);
const endpoint = '/admin/vod/local';
const session = ref(null), selectedFile = ref(null), hashing = ref(false), hashProgress = ref(0), running = ref(false), loading = ref(false), cancelling = ref(false), error = ref('');
const account = String(auth.admin?.id || ''), storageKey = 'gcw_vod_local_' + props.environment + '_' + account + '_create';
let disposed = false, generation = 0, uploadEpoch = 0, runner, hashTask;
const sizeText = value => (value / 1024 / 1024).toFixed(1) + ' MiB';
const uploadedBytes = computed(() => session.value?.uploadedBytes ?? session.value?.parts?.reduce((sum, part) => sum + part.size, 0) ?? 0);
const uploadPercent = computed(() => percent(uploadedBytes.value, session.value?.size));
const stateLabel = computed(() => ({ UPLOADING: (running.value ? '上传到服务器 ' : '待继续上传 ') + uploadPercent.value + '%', QUEUED: '等待合并校验', PROCESSING: '合并校验', READY: '已交给 VOD 导入任务', FAILED: '处理失败', EXPIRED: '上传已过期', INVALIDATED: '上传已作废', CANCELLED: '已取消' })[session.value?.state] || '');
function pause() { uploadEpoch++; runner?.pause(); running.value = false; }
function stop() { generation++; pause(); hashTask?.cancel(); hashing.value = false; }
function close() { stop(); emit('change'); emit('close'); }
async function selectFile(event) {
  const file = event.target.files[0]; event.target.value = ''; if (!file) return;
  if (!file.name.toLowerCase().endsWith('.mp4')) { error.value = '请选择 MP4 文件。'; return; }
  if (!file.size || file.size > props.maxBytes) { error.value = '文件大小须大于零且不超过 ' + sizeText(props.maxBytes) + '。'; return; }
  stop(); const turn = generation; selectedFile.value = null; error.value = ''; hashing.value = true; hashProgress.value = 0;
  hashTask = hashFile(file, value => { if (turn === generation && !disposed) hashProgress.value = value; });
  try {
    const digest = await hashTask.promise; if (disposed || turn !== generation) return;
    if (session.value) {
      if (session.value.state !== 'UPLOADING' || session.value.size !== file.size || session.value.sha256 !== digest) throw new Error('所选文件与原任务不一致，请重新选择原文件。');
    } else {
      let pending; try { pending = JSON.parse(localStorage.getItem(storageKey) || 'null'); } catch {}
      const requestKey = pending?.sha256 === digest && pending?.size === file.size ? pending.requestKey : crypto.randomUUID();
      try { localStorage.setItem(storageKey, JSON.stringify({ sha256: digest, size: file.size, requestKey })); } catch {}
      const created = await api.post(endpoint + '/uploads', { name: file.name, size: file.size, sha256: digest, requestKey });
      try { localStorage.removeItem(storageKey); } catch {}
      emit('change'); if (disposed || turn !== generation) return; session.value = created;
    }
    selectedFile.value = file; hashing.value = false; resume();
  } catch (e) { if (!disposed && turn === generation) error.value = e.message; }
  finally { if (turn === generation) hashing.value = false; }
}
function resume() {
  if (!session.value || !selectedFile.value || running.value) return;
  error.value = ''; running.value = true; const turn = ++uploadEpoch;
  runner = new UploadRunner(session.value, selectedFile.value, state => {
    if (disposed || turn !== uploadEpoch) return; session.value = state;
    if (state.state !== 'UPLOADING') { running.value = false; emit('change'); }
  }, e => { if (!disposed && turn === uploadEpoch) { running.value = false; error.value = e.message; emit('change'); } }, endpoint);
  runner.run();
}
async function cancel() {
  stop(); cancelling.value = true;
  try { await api.post(endpoint + '/uploads/' + session.value.id + '/cancel'); emit('change'); emit('close'); }
  catch (e) { if (!disposed) error.value = e.message; }
  finally { cancelling.value = false; }
}
onMounted(async () => {
  if (!props.task) return; loading.value = true;
  try { const result = await api.get(endpoint + '/uploads/' + props.task.localUploadId); if (!disposed) session.value = result; }
  catch (e) { if (!disposed) error.value = e.message; } finally { loading.value = false; }
});
watch(() => String(auth.admin?.id || ''), value => { if (value !== account) close(); });
onBeforeUnmount(() => { disposed = true; stop(); });
</script>

<style scoped>
.vod-local-drawer{width:min(640px,100%);padding:28px}.local-heading{gap:16px;margin-bottom:24px}.local-heading h2{margin:0;font-size:21px}.local-close{display:grid;place-items:center;width:40px;height:40px;flex:none;padding:0}.local-hint,.local-meta{color:var(--sage);font-size:13px;line-height:1.7}.local-session{margin-top:24px}.local-name{display:block;font-size:15px;overflow-wrap:anywhere}.local-meta{gap:8px;margin:12px 0;flex-wrap:wrap}.local-session progress{display:block;width:100%;height:8px;accent-color:var(--ink)}.local-actions{display:flex;gap:10px;flex-wrap:wrap;margin-top:20px}.local-actions button{display:flex;align-items:center;gap:6px;min-height:42px;white-space:nowrap}.local-error{color:var(--gcw-legacy-a12d2d,#a12d2d);font-size:14px;overflow-wrap:anywhere}.vod-local-drawer input{max-width:100%;min-width:0} @media(max-width:600px){.vod-local-drawer{padding:20px 16px calc(24px + env(safe-area-inset-bottom))}.local-heading h2{font-size:19px}}
</style>
