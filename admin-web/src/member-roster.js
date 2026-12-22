export const roles={admin:'管理员',operator:'运营',assistant:'助教',member:'会员'};
export const statuses={active:'有效',paused:'暂停',expired:'已停用'};

export function yearOptions(state){
  const year=Number(state.meta?.currentYear)||new Date().getFullYear();
  return [...new Set([...(state.enums?.years||[]),...Array.from({length:6},(_,i)=>year-2+i)])].map(Number).sort((a,b)=>b-a);
}

export function parseMemberCsv(text){
  const records=[];let cells=[],cell='',quoted=false;
  const finishCell=()=>{cells.push(cell.trim());cell='';};
  const finishRow=()=>{finishCell();if(cells.some(Boolean)&&!cells[0].startsWith('#'))records.push(cells);cells=[];};
  const input=text.replace(/^\uFEFF/,'');
  for(let i=0;i<input.length;i++){
    const char=input[i];
    if(char==='"'){if(quoted&&input[i+1]==='"'){cell+='"';i++;}else quoted=!quoted;}
    else if(char===','&&!quoted)finishCell();
    else if((char==='\r'||char==='\n')&&!quoted){if(char==='\r'&&input[i+1]==='\n')i++;finishRow();}
    else cell+=char;
  }
  if(quoted)throw new Error('CSV 引号未闭合，请检查文件内容');
  if(cell||cells.length)finishRow();
  return records.filter(row=>!['手机号','联系方式','contact'].includes(row[1])).map(row=>{
    const legacy=/^\d{4}-\d{2}-\d{2}$/.test(row[3]||'')||(row.length>=6&&!row[3]&&!/^\d{4}$/.test(row[5]||'')&&/^\d+$/.test(row[4]||''));
    return {display_name:row[0]||'',contact:row[1]||'',role:row[2]||'member',group_no:row[legacy?4:3]||'',rights:row[legacy?5:4]||'',member_year:legacy?'':row[5]||''};
  });
}
export function toCsv(rows){return '\uFEFF'+rows.map(row=>row.map(value=>'"'+String(value??'').replace(/"/g,'""')+'"').join(',')).join('\n');}
export function downloadText(filename,text,type='text/csv;charset=utf-8'){
  const url=URL.createObjectURL(new Blob([text],{type})),link=document.createElement('a');
  link.href=url;link.download=filename;link.click();setTimeout(()=>URL.revokeObjectURL(url),0);
}
export async function copyText(text){
  try{await navigator.clipboard.writeText(text);return true;}catch{}
  const field=document.createElement('textarea');field.value=text;field.readOnly=true;
  field.style.cssText='position:fixed;left:-10000px;top:0';document.body.append(field);field.select();
  try{return document.execCommand('copy');}catch{return false;}finally{field.remove();}
}
