function wrapLines(ctx,text,maxWidth){
  const lines=[];
  String(text||'').split('\n').forEach(function(paragraph){
    let line='';
    for(const ch of Array.from(paragraph)){const next=line+ch;if(line&&ctx.measureText(next).width>maxWidth){lines.push(line);line=ch;}else line=next;}
    lines.push(line);
  });
  if(lines.length===1&&!lines[0])return [];
  return lines;
}
function layout(ctx,post){
  ctx.font='bold 40px sans-serif';const title=wrapLines(ctx,post.title,638);
  ctx.font='30px sans-serif';const body=wrapLines(ctx,post.body,638);
  return {width:750,height:644+title.length*58+body.length*52,title:title,body:body};
}
function draw(ctx,post,state,plan,theme){
  const input=theme||{},forest=require('./appearance-core').contract.presets['forest-original-v1'].tokens;
  const tokens=Object.fromEntries(Object.entries(input.tokens||{}).filter(([key,value])=>input.basePreset!=='forest-original-v1'||value!==forest[key])),orange=input.basePreset==='orange-light-v1.3';
  const W=750,pad=56,maxW=638,profile=(state||{}).profile||{},name=String(post.name==='我'?profile.displayName||'我':post.name||'会员');
  ctx.fillStyle=tokens.bg||'#f8f8f2';ctx.fillRect(0,0,W,plan.height);
  ctx.fillStyle=tokens.brand||'#3b5436';ctx.fillRect(0,0,W,170);
  ctx.fillStyle=tokens.bar||'#e88943';ctx.beginPath();ctx.arc(W-74,62,13,0,Math.PI*2);ctx.fill();
  ctx.fillStyle=tokens.onBrand||'#ffffff';ctx.font='bold 36px sans-serif';ctx.fillText('只管去做 · 成长会',pad,86);
  ctx.fillStyle=orange?tokens.onBrand:'#cfdcc6';ctx.font='23px sans-serif';ctx.fillText('一年一年，慢慢来',pad,130);
  let y=240;
  ctx.fillStyle=tokens.bar||'#78966d';ctx.beginPath();ctx.arc(pad+32,y-12,32,0,Math.PI*2);ctx.fill();
  ctx.fillStyle=tokens.onBrand||'#ffffff';ctx.font='bold 30px sans-serif';ctx.textAlign='center';ctx.fillText(Array.from(name).slice(-1).join(''),pad+32,y);ctx.textAlign='left';
  ctx.fillStyle=tokens.body||'#293a2a';ctx.font='bold 29px sans-serif';ctx.fillText(name,pad+82,y-6,maxW-82);
  ctx.fillStyle=tokens.meta||'#71866a';ctx.font='22px sans-serif';ctx.fillText(String(post.createdAt||'').slice(0,10)+' · '+((state.config||{}).currentYear||'')+' 年度',pad+82,y+28);
  y+=86;ctx.fillStyle=orange?tokens.link:tokens.bar||'#e88943';ctx.font='24px sans-serif';ctx.fillText('# '+(post.tag||'成长记录'),pad,y,maxW);
  y+=58;ctx.fillStyle=tokens.body||'#293a2a';ctx.font='bold 40px sans-serif';
  plan.title.forEach(function(line){ctx.fillText(line,pad,y);y+=58;});
  y+=8;ctx.fillStyle=tokens.line||'#e5e9df';ctx.fillRect(pad,y,maxW,2);y+=40;
  ctx.fillStyle=tokens.body||'#293a2a';ctx.font='30px sans-serif';plan.body.forEach(function(line){ctx.fillText(line,pad,y);y+=52;});
  y+=46;ctx.fillStyle=tokens.bar||'#e88943';ctx.fillRect(pad,y,62,5);y+=48;
  ctx.fillStyle=tokens.brand||'#3b5436';ctx.font='bold 26px sans-serif';ctx.fillText('只管去做成长会',pad,y);
  ctx.fillStyle=tokens.meta||'#71866a';ctx.font='22px sans-serif';ctx.fillText('把这一刻，分享给同路的人',pad,y+40);ctx.fillText('长按图片保存到相册，再发到群或朋友圈',pad,y+78);
}
module.exports={wrapLines,layout,draw};
