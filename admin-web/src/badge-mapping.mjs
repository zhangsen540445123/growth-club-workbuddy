export function artworkRef(slot) {
  return slot?.imageId ? {imageId:slot.imageId,builtinPath:null} : slot?.builtinPath ? {imageId:null,builtinPath:slot.builtinPath} : {imageId:null,builtinPath:null};
}
export function moveArtwork(slots, source, target) {
  if (!target || source.key === target) return slots;
  const next=slots.map(s=>({...s})),to=next.find(s=>s.key===target);
  if (!to) return slots;
  const from=source.key && next.find(s=>s.key===source.key),art=artworkRef(from||source);
  if (!art.imageId&&!art.builtinPath) return slots;
  if(from)Object.assign(from,artworkRef(to));
  else if(art.imageId){const existing=next.find(s=>s.imageId===art.imageId);if(existing)Object.assign(existing,artworkRef(to));}
  Object.assign(to,art);
  return next;
}
