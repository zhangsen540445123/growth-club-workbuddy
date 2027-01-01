const BRAND='只管去做成长会';
const COVER='/assets/share-cover.png';
const SQUARE='/assets/share-square.png';
const HOME='/pages/index/index';
const LIST='/pages/public-list/public-list';

function contentType(value){return value==='course'||value==='qa'?value:'all';}
function listTitle(type){return type==='course'?BRAND+' · 公开课程':type==='qa'?BRAND+' · 公开答疑':BRAND+' · 公开课程与答疑';}
function contentId(value){const id=String(value===undefined?'':value);return /^[1-9]\d{0,18}$/.test(id)?id:'';}
function home(){return {title:BRAND,path:HOME,imageUrl:COVER};}
function list(type){type=contentType(type);return {title:listTitle(type),path:LIST+'?type='+type,imageUrl:COVER};}
function listTimeline(type){type=contentType(type);return {title:listTitle(type),query:'type='+type,imageUrl:SQUARE};}
function article(item){
  const id=item&&contentId(item.id);
  if(!id)return null;
  const title=typeof item.title==='string'?item.title.replace(/\s+/g,' ').trim():'';
  return {id,title:title?Array.from(title).slice(0,80).join(''):listTitle(contentType(item.type))};
}
function detail(item){const value=article(item);return value?{title:value.title,path:'/pages/public-detail/public-detail?id='+value.id,imageUrl:COVER}:home();}
function detailTimeline(item){const value=article(item);return {title:value?value.title:BRAND,query:value?'id='+value.id:'',imageUrl:SQUARE};}
function enable(timeline){
  if(!timeline&&typeof wx.hideShareMenu==='function')wx.hideShareMenu({menus:['shareTimeline']});
  if(typeof wx.showShareMenu==='function')wx.showShareMenu({menus:timeline?['shareAppMessage','shareTimeline']:['shareAppMessage']});
}
function disable(){if(typeof wx.hideShareMenu==='function')wx.hideShareMenu({menus:['shareAppMessage','shareTimeline']});}
function postEvent(event,data){
  const id=event&&event.from==='button'&&contentId((event.target&&event.target.dataset||{}).postId);
  if(!id)return null;
  const st=data||{},post=[st.uiPost].concat((st.state||{}).posts||[]).find(p=>p&&String(p.id)===id&&!p.private&&!p.hidden);
  return post?{title:BRAND+' · 伙伴动态',path:HOME+'?post='+id,imageUrl:COVER}:null;
}
function publicCourse(item){const c=article(item);return c?{title:c.title,path:'/pages/public-detail/public-detail?courseId='+c.id,imageUrl:COVER}:home();}
module.exports={publicCourse,postEvent,home,list,listTimeline,article,detail,detailTimeline,enable,disable};
