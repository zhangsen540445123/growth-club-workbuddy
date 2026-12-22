import { createSHA256 } from 'hash-wasm';

self.onmessage = async ({ data: { id, file } }) => {
  try {
    const hash = await createSHA256();
    hash.init();
    const blockBytes = 4 * 1024 * 1024;
    for (let offset = 0; offset < file.size; offset += blockBytes) {
      hash.update(new Uint8Array(await file.slice(offset, offset + blockBytes).arrayBuffer()));
      self.postMessage({ id, progress: Math.min(1, (offset + blockBytes) / file.size) });
    }
    self.postMessage({ id, hash: hash.digest('hex') });
  } catch (error) {
    self.postMessage({ id, error: error.message || '文件校验失败' });
  }
};
