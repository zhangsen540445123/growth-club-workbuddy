export function recordingSizeText(value) {
  const bytes = Number(value);
  if (!Number.isFinite(bytes) || bytes <= 0) return '大小暂不可用';
  if (bytes < 10000) return '<0.01 MB';
  const [unit, divisor] = bytes >= 1e12 ? ['TB', 1e12] : bytes >= 1e9 ? ['GB', 1e9] : ['MB', 1e6];
  return (bytes / divisor).toFixed(2) + ' ' + unit;
}
