const tags=new Set(['P','BR','STRONG','B','EM','I','U','S','UL','OL','LI','BLOCKQUOTE','H1','H2','H3','IMG']);
export function postImageKey(src){return /^\/api\/files\/public\/[a-f0-9]{32}$/.test(src||'')?src.split('/').pop():'';}
export function cleanPostHtml(html){
  // An inert document prevents sanitization from fetching protected image URLs.
  const source=document.createElement('template');source.innerHTML=html||'';
  const inert=source.content.ownerDocument,output=inert.createElement('div');
  function copy(node,parent){
    if(node.nodeType===3){parent.append(inert.createTextNode(node.textContent));return;}
    if(node.nodeType!==1||['SCRIPT','STYLE','IFRAME','OBJECT','SVG'].includes(node.tagName))return;
    if(!tags.has(node.tagName)){node.childNodes.forEach(child=>copy(child,parent));return;}
    if(node.tagName==='OL'&&Array.from(node.children).some(li=>li.dataset.list)){
      let group;
      for(const item of node.children){
        const type=item.dataset.list==='bullet'?'ul':'ol';
        if(!group||group.tagName.toLowerCase()!==type){group=inert.createElement(type);parent.append(group);}
        copy(item,group);
      }
      return;
    }
    let tag=node.tagName.toLowerCase();
    const element=inert.createElement(tag);
    if(tag==='img'){
      const key=postImageKey(node.getAttribute('data-source')||node.getAttribute('src'));
      if(!key)return;
      element.setAttribute('src','/api/files/public/'+key);
    }else node.childNodes.forEach(child=>copy(child,element));
    parent.append(element);
  }
  source.content.childNodes.forEach(node=>copy(node,output));
  return output.innerHTML;
}
export function createPostImages(){
  const entries=new Map();let active=true;
  async function load(source){
    if(!postImageKey(source))throw Error('图片地址无效');
    if(entries.has(source))return entries.get(source);
    const token=localStorage.getItem('gcw_admin_token');
    const task=fetch(source,{headers:{Authorization:'Bearer '+token},cache:'no-store'}).then(async response=>{
      if(!response.ok)throw Error('配图加载失败，请重新打开重试');
      const blob=await response.blob();
      if(!active||token!==localStorage.getItem('gcw_admin_token'))throw Error('登录状态已变化');
      return URL.createObjectURL(blob);
    }).catch(error=>{entries.delete(source);throw error;});
    entries.set(source,task);return task;
  }
  function dispose(){active=false;for(const task of entries.values())task.then(url=>URL.revokeObjectURL(url)).catch(()=>{});entries.clear();}
  return {load,dispose};
}
