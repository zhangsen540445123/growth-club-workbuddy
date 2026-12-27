import api from '../api';
import HashWorker from './hash.worker?worker';

export function hashFile(file, progress = () => {}) {
  const worker = new HashWorker();
  let cancel;
  const promise = new Promise((resolve, reject) => {
    cancel = () => { worker.terminate(); reject(new Error('文件校验已取消。')); };
    worker.onmessage = ({ data }) => {
      if (data.error) { worker.terminate(); reject(new Error(data.error)); }
      else if (data.hash) { worker.terminate(); resolve(data.hash); }
      else progress(data.progress);
    };
    worker.onerror = () => { worker.terminate(); reject(new Error('文件校验失败，请重新选择文件。')); };
    worker.postMessage({ id: 1, file });
  });
  return { promise, cancel };
}

export class UploadRunner {
  constructor(session, file, onState, onError, basePath = '/admin/media') {
    this.session = session; this.file = file; this.onState = onState; this.onError = onError;
    this.stopped = false; this.controllers = new Set(); this.progress = new Map();
    this.basePath = basePath;
  }
  pause() { this.stopped = true; for (const controller of this.controllers) controller.abort(); this.controllers.clear(); }
  async run() {
    try {
      const current = await api.get(this.basePath + '/uploads/' + this.session.id);
      if (this.stopped) return;
      this.session = current;
      if (current.state !== 'UPLOADING') { this.onState(current); return; }
      const done = new Set(current.parts.map(p => p.partIndex));
      const pending = Array.from({ length: current.partCount }, (_, index) => index).filter(index => !done.has(index));
      let completed = current.parts.reduce((sum, part) => sum + part.size, 0);
      const notify = () => { if (!this.stopped) this.onState({ ...this.session, uploadedBytes: completed + [...this.progress.values()].reduce((a, b) => a + b, 0) }); };
      const send = async () => {
        while (!this.stopped && pending.length) {
          const index = pending.shift();
          const blob = this.file.slice(index * current.chunkBytes, Math.min(this.file.size, (index + 1) * current.chunkBytes));
          const digest = hashFile(blob);
          const hash = await digest.promise;
          for (let attempt = 0; attempt < 4 && !this.stopped; attempt++) {
            const controller = new AbortController(); this.controllers.add(controller);
            try {
              await api.put(this.basePath + '/uploads/' + current.id + '/parts/' + index, blob, {
                headers: { 'Content-Type': 'application/octet-stream', 'X-Chunk-SHA256': hash },
                timeout: 120000, signal: controller.signal,
                onUploadProgress: event => { this.progress.set(index, Math.min(blob.size, event.loaded)); notify(); }
              });
              this.progress.delete(index); completed += blob.size; notify(); break;
            } catch (error) {
              this.progress.delete(index);
              if (this.stopped) return;
              if (attempt === 3 || (error.status && error.status < 500 && error.status !== 409)) throw error;
              await new Promise(resolve => setTimeout(resolve, 500 * 2 ** attempt));
            } finally { this.controllers.delete(controller); }
          }
        }
      };
      await Promise.all([send(), send()]);
      if (!this.stopped) this.onState(await api.post(this.basePath + '/uploads/' + current.id + '/complete'));
    } catch (error) {
      if (!this.stopped) { this.pause(); this.onError(error); }
    }
  }
}
