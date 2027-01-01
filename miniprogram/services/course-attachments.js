const {currentBaseUrl}=require('../config/env');
const {getToken}=require('./request');
function open(courseId,file,isPublic){
  if(!file||!file.id)return Promise.reject(new Error('附件不存在'));
  const token=getToken(),url=currentBaseUrl()+(isPublic?'/public':'/member')+'/courses/'+courseId+'/attachments/'+file.id;
  return new Promise((resolve,reject)=>wx.downloadFile({url,header:isPublic?{}:{Authorization:'Bearer '+token},timeout:60000,success:r=>{
    if(!isPublic&&token!==getToken())return reject(new Error('登录状态已变化'));
    if(r.statusCode!==200||!r.tempFilePath)return reject(new Error('附件已移除或暂不可用'));
    if(/^image\//.test(file.contentType||'')){wx.previewImage({urls:[r.tempFilePath],current:r.tempFilePath,success:resolve,fail:()=>reject(new Error('图片打开失败'))});return;}
    const ext=String(file.name||'').split('.').pop().toLowerCase();
    wx.openDocument({filePath:r.tempFilePath,...(['pdf','doc','docx','ppt','pptx'].includes(ext)?{fileType:ext}:{}),showMenu:true,success:resolve,fail:()=>reject(new Error('文档打开失败，请在微信中重试'))});
  },fail:()=>reject(new Error('附件下载失败，请稍后重试'))}));
}
module.exports={open};
