const {request}=require('./request');
const {currentBaseUrl}=require('../config/env');
function playback(courseId,purpose){
  return request('/member/courses/'+courseId+'/playback',{method:'POST',data:{purpose:purpose||'play'}}).then(function(value){
    let url=String(value.url||'');
    if(url.indexOf('/api/')===0)url=currentBaseUrl().replace(/\/api\/?$/,'')+url;
    if(!/^https?:\/\//i.test(url))throw new Error('视频地址无效，请联系管理员');
    return Object.assign({},value,{url:url});
  });
}
module.exports={playback:playback};
