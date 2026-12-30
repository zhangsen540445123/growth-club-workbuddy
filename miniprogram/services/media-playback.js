const {request}=require('./request');
const {currentBaseUrl}=require('../config/env');
function selectPlayback(value,format){
  const variant=format&&(value.variants||[]).find(function(item){return item.format===format;});
  let url=String(variant?variant.url:value.url||'');
  if(url.indexOf('/api/')===0)url=currentBaseUrl().replace(/\/api\/?$/,'')+url;
  if(!/^https?:\/\//i.test(url))throw new Error('视频地址无效，请联系管理员');
  return Object.assign({},value,{url:url,format:variant?variant.format:value.contentType==='application/vnd.apple.mpegurl'?'m3u8':'mp4'});
}
function playback(courseId,purpose,format){
  return request('/member/courses/'+courseId+'/playback',{method:'POST',data:{purpose:purpose||'play'}}).then(function(value){
    return selectPlayback(value,format);
  });
}
module.exports={playback:playback,selectPlayback:selectPlayback};
