export const localSource = item => item.sourceType === 'LOCAL_UPLOAD';
export const sourceLabel = item => localSource(item) ? '本地上传' : '腾讯会议录像';
export const percent = (value, total) => total > 0 ? Math.min(100, Math.max(0, Math.floor((value || 0) / total * 100))) : 0;
export function taskProgress(item) {
  const local = localSource(item);
  const first = local ? Math.max(item.receivedBytes || 0, item.downloadedBytes || 0) : item.downloadedBytes;
  return {
    value: Math.min(item.expectedBytes * 2, (first || 0) + (item.uploadedBytes || 0)),
    max: item.expectedBytes * 2,
    text: `${local ? '上传到服务器' : '下载到服务器'} ${percent(first, item.expectedBytes)}% · 上传 VOD ${percent(item.uploadedBytes, item.expectedBytes)}%`
  };
}
