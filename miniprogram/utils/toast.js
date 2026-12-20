const listeners=[];
const entries=[];
let nextId=0;

function snapshot(){return entries.map(function(entry){return {id:entry.id,title:entry.title};});}
function notify(){const items=snapshot();listeners.slice().forEach(function(listener){listener(items);});}
function subscribe(listener){
  listeners.push(listener);
  listener(snapshot());
  return function(){const index=listeners.indexOf(listener);if(index>=0)listeners.splice(index,1);};
}
function show(title,options){
  const text=String(title==null?'':title);
  const requested=Number(options&&options.duration);
  const duration=requested>0?requested:2100;
  if(!listeners.length){
    wx.showToast({title:text,icon:'none',duration:duration});
    return;
  }
  const entry={id:++nextId,title:text};
  entries.push(entry);
  notify();
  setTimeout(function(){
    const index=entries.indexOf(entry);
    if(index>=0)entries.splice(index,1);
    notify();
  },duration);
}

module.exports={show,subscribe};
