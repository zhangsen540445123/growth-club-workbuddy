const collections = {appearance: '/admin/appearance/themes', badges: '/admin/badge-themes'};

export function activeThemeFirst(themes, activeId) {
  return [...themes].sort((a,b) => Number(b.id === activeId) - Number(a.id === activeId));
}

function collection(scope) {
  if (!collections[scope]) throw new Error('未知主题类型。');
  return collections[scope];
}

export function publishThemeVersion(api, scope, theme) {
  return api.post(`${collection(scope)}/${theme.id}/publish`, {revision: theme.revision});
}

export function themeDeleteReason(scope, theme, active) {
  collection(scope);
  if (theme.id === active.themeId) return '当前启用中，请先启用其他主题再删除。';
  if (scope === 'appearance' ? ['forest-original-v1','orange-light-v1.3'].includes(theme.id) : theme.id === 'builtin') return '内置主题是默认模板，不能删除。';
  return '';
}

export async function deleteThemeVersion(api, scope, theme, active, confirm) {
  const reason = themeDeleteReason(scope, theme, active);
  if (reason) throw new Error(reason);
  if (!await confirm(`确定删除“${theme.name}”吗？删除后无法恢复，需要重新创建或导入。共享图片文件会保留，其他主题不受影响。`)) return false;
  await api.delete(`${collection(scope)}/${theme.id}`, {params: {revision: theme.revision}});
  return true;
}

// A list activation validates the saved version immediately before switching it.
// Publishing never calls this function or changes the active theme.
export async function activateThemeVersion(api, scope, theme, active) {
  if (theme.status !== 'published') throw new Error('请先发布主题，再单独启用。');
  const path = `${collection(scope)}/${theme.id}`;
  const preview = scope === 'appearance'
    ? await api.post(`${path}/preview`, {revision: theme.revision})
    : await api.get(`${path}/preview`, {params: {revision: theme.revision}});
  if (preview.missing?.length) throw new Error(`缺少有效图片：${preview.missing.join('、')}`);
  const payload = scope === 'appearance'
    ? {revision: preview.previewRevision, previewHash: preview.previewHash, activeVersion: active.version}
    : {revision: preview.previewRevision, previewCatalogHash: preview.previewCatalogHash};
  return api.post(`${path}/activate`, payload);
}
