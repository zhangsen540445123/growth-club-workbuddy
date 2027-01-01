const {request}=require('./request');
const {currentBaseUrl}=require('../config/env');
function imageUrl(contentId,imageId){return /^[1-9]\d*$/.test(String(imageId))?currentBaseUrl()+'/public/contents/'+contentId+'/images/'+imageId:'';}
function decorate(item){return Object.assign({},item,{routeKey:(item.courseId?'course:':'content:')+item.id,coverUrl:imageUrl(item.id,item.coverImageId),blocks:(item.blocks||[]).map(b=>Object.assign({},b,b.type==='image'?{url:imageUrl(item.id,b.imageId)}:{}))});}
function list(options){return request('/public/library',{data:options||{},header:{Authorization:''}}).then(r=>Object.assign({},r,{items:(r.items||[]).map(decorate)}));}
function detail(id){return request('/public/contents/'+id,{header:{Authorization:''}}).then(decorate);}
module.exports={list,detail,imageUrl,decorate};
