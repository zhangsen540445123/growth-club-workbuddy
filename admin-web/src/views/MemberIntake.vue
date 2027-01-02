<template>
  <div v-if="can(state,'manage_invites')" class="card">
    <div class="row between"><h2>待认领名单</h2><button v-if="can(state,'export_csv')" @click="exportPending">导出清单</button></div>
    <p class="muted">已登记手机号、本人还没登录过的用户。对方用这个手机号完成微信授权登录即自动认领，无需注册；认领后自动出现在上面的会员名册里。</p>
    <div v-if="pending.length" class="table-scroll" tabindex="0" role="region" aria-label="待认领名单"><table>
      <tr><th>会员编号</th><th>姓名 / 角色</th><th>年度</th><th>手机号</th><th>操作</th></tr>
      <tr v-for="item in pending" :key="item.id"><td>{{item.memberNo||'—'}}</td><td>{{item.displayName}} · {{roles[item.role]||item.role}}</td><td>{{item.memberYear||'—'}}</td><td>{{item.contact||'—'}}</td><td><div class="intake-actions"><button :disabled="busy" title="编辑待认领用户" @click="edit(item)"><Pencil :size="14" aria-hidden="true"/>编辑</button><button class="danger" :disabled="busy" @click="remove(item)">删除</button></div></td></tr>
    </table></div>
    <p v-else class="empty">暂无待认领用户</p>
    <p class="muted">共 {{pending.length}} 条待认领；手机号全局唯一，一个号码只能对应一个身份。</p>
  </div>
  <div v-if="panel" class="drawer-mask" @click.self="close"><div class="drawer">
    <div class="row between"><h2>{{panel==='edit'?'编辑待认领用户':panel==='create'?'添加新用户':panel==='import'?'批量导入会员信息':panel==='copy'?'复制清单':'导入结果'}}</h2><button :disabled="busy" @click="close">关闭</button></div>
    <form v-if="panel==='edit'" class="pending-edit" :aria-busy="busy" @submit.prevent="saveEdit">
      <label for="pending-name">姓名 / 昵称</label><input id="pending-name" v-model="editForm.display_name" maxlength="64" :disabled="busy" required/>
      <label for="pending-contact">手机号</label><input id="pending-contact" v-model="editForm.contact" type="tel" maxlength="24" :disabled="busy" required/>
      <button class="primary" :disabled="busy">{{busy?'保存中…':'保存修改'}}</button>
    </form>
    <form v-else-if="panel==='create'" @submit.prevent="create">
      <label>姓名 / 昵称</label><input v-model="form.display_name" placeholder="例如：晓曼"/>
      <label>手机号</label><input v-model="form.contact" type="tel" maxlength="24" placeholder="11 位手机号，对方用它登录" required/>
      <label>身份</label><select v-model="form.role"><option v-for="(label,key) in roles" :key="key" :value="key">{{label}}</option></select>
      <label>会籍年度</label><select v-model.number="form.member_year"><option v-for="year in years" :key="year" :value="year">{{year}} 年度</option></select>
      <p class="muted">添加后，本人用这个手机号完成微信授权登录即自动成为会员。</p>
      <button class="primary" :disabled="busy">{{busy?'添加中…':'添加'}}</button>
    </form>
    <template v-else-if="panel==='import'">
      <label>本次导入的会员年度（整批打这个标签）</label><select v-model.number="batchYear"><option v-for="year in years" :key="year" :value="year">{{year}} 年度</option></select>
      <p class="muted">每行一位，格式：昵称,手机号,角色,小组,权益说明,年度（后 4 项可空，末列年度可单独覆盖本批设置）。也支持选择 .csv 文件，一次最多 200 位；手机号在册即可登录，不设有效期。</p>
      <label>粘贴 CSV 内容</label><textarea v-model="csv" rows="8" placeholder="张三,13800138000,member,1,年度会员,2027&#10;李四,13800138001,assistant,2,助教"></textarea>
      <label>或选择 CSV 文件</label><input type="file" accept=".csv,text/csv" @change="readCsv"/>
      <p class="muted">角色可用：member / assistant / operator / admin；重复手机号会自动跳过。旧版含有效期的 CSV 仍可导入，有效期不再生效。</p>
      <button class="primary" :disabled="busy" @click="importCsv">{{busy?'导入中…':'解析并导入'}}</button>
    </template>
    <template v-else-if="panel==='result'">
      <p>成功添加 <b>{{result.created}}</b> 位用户；跳过 {{result.skipped.length}} 条。</p>
      <div class="table-scroll" tabindex="0" role="region" aria-label="导入结果"><table><tr><th>会员编号</th><th>昵称</th><th>手机号</th><th>年度</th></tr><tr v-for="item in result.items" :key="item.id||item.member_no"><td>{{item.member_no}}</td><td>{{item.display_name}}</td><td>{{item.contact}}</td><td>{{item.member_year||batchYear}}</td></tr></table></div>
      <p v-if="result.skipped.length" class="muted">跳过：<span v-for="(item,index) in result.skipped" :key="index">{{index?'；':''}}第 {{item.row||index+1}} 条 · {{item.display_name||'未填写姓名'}} · {{item.contact||'空手机号'}}（{{item.reason}}）</span></p>
      <div class="row" style="margin-top:16px"><button class="primary" @click="downloadImport">导出名册 CSV</button><button @click="copyImport">复制清单</button></div>
      <p v-if="result.created>0" class="muted">已添加的用户用登记的手机号完成微信授权登录即自动成为会员。</p>
      <p v-else class="muted">本次未添加用户，请查看上方跳过原因并核对名单。</p>
    </template>
    <template v-else><textarea readonly rows="12" :value="importText" @focus="$event.target.select()"></textarea></template>
    <p v-if="error" class="notice" role="alert">{{error}}</p>
  </div></div>
</template>
<script setup>
import {computed,reactive,ref} from 'vue';
import {Pencil} from '@lucide/vue';
import api from '../api';
import {can} from '../permissions';
import {roles,yearOptions,parseMemberCsv,toCsv,downloadText,copyText} from '../member-roster';
const props=defineProps({state:{type:Object,default:()=>({})}}),emit=defineEmits(['refresh']);
const panel=ref(''),busy=ref(false),error=ref(''),csv=ref(''),result=ref({created:0,items:[],skipped:[]});
const years=computed(()=>yearOptions(props.state)),pending=computed(()=>(props.state.invites||[]).filter(item=>item.status==='pending'));
const batchYear=ref(new Date().getFullYear()),form=reactive({display_name:'',contact:'',role:'member',member_year:new Date().getFullYear()});
const editingId=ref(null),editForm=reactive({display_name:'',contact:''});
function edit(item){if(busy.value)return;editingId.value=item.id;Object.assign(editForm,{display_name:item.displayName||'',contact:item.contact||''});error.value='';panel.value='edit';}
async function saveEdit(){
  if(busy.value||editingId.value==null)return;error.value='';
  const name=editForm.display_name.trim(),contact=editForm.contact.replace(/[\s\u00a0-]+/g,'').replace(/^(?:\+86|0086|86)(?=1\d{10}$)/,'');
  if(!name||name.length>64){error.value='姓名不能为空，且不能超过 64 个字符。';return;}
  if(!/^1\d{10}$/.test(contact)){error.value='请填写有效的 11 位手机号。';return;}
  busy.value=true;
  try{await api.post('/admin/invites/'+editingId.value,{display_name:name,contact});panel.value='';editingId.value=null;emit('refresh');}catch(e){error.value=e.message;}finally{busy.value=false;}
}
function open(mode){error.value='';panel.value=mode;if(mode==='create')Object.assign(form,{display_name:'',contact:'',role:'member',member_year:props.state.meta?.currentYear||new Date().getFullYear()});if(mode==='import')batchYear.value=props.state.meta?.currentYear||new Date().getFullYear();}
function close(){if(!busy.value){panel.value='';error.value='';}}
defineExpose({open});
async function create(){
  if(busy.value)return;busy.value=true;error.value='';
  try{await api.post('/admin/invites',{...form,display_name:form.display_name.trim()||'新会员'});panel.value='';emit('refresh');}catch(e){error.value=e.message;}finally{busy.value=false;}
}
async function remove(item){
  if(!confirm('确定从待认领名单删除「'+item.displayName+'」吗？'))return;busy.value=true;
  try{await api.delete('/admin/invites/'+item.id);emit('refresh');}catch(e){alert(e.message);}finally{busy.value=false;}
}
async function exportPending(){try{const r=await api.post('/admin/export-csv',{kind:'invites'});downloadText(r.filename,r.csv);}catch(e){alert(e.message);}}
async function readCsv(event){try{const file=event.target.files[0];if(file)csv.value=await file.text();}catch(e){error.value=e.message;}}
async function importCsv(){
  if(busy.value)return;error.value='';
  try{
    const members=parseMemberCsv(csv.value);if(!members.length)throw new Error('请先粘贴或选择 CSV 内容');if(members.length>200)throw new Error('一次最多导入 200 位会员');
    if(!confirm('将导入 '+members.length+' 位会员信息，确定继续吗？'))return;busy.value=true;
    const r=await api.post('/admin/members/import',{members,year:batchYear.value});result.value={created:r.created||0,items:r.items||[],skipped:r.skipped||[]};csv.value='';panel.value='result';emit('refresh');
  }catch(e){error.value=e.message;}finally{busy.value=false;}
}
const importRows=computed(()=>[['会员编号','昵称','手机号','角色','年度'],...result.value.items.map(item=>[item.member_no,item.display_name,item.contact,roles[item.role]||item.role,item.member_year||batchYear.value])]);
const importText=computed(()=>importRows.value.map(row=>row.join('  ')).join('\n'));
function downloadImport(){downloadText('growth-club-imported-members.csv',toCsv(importRows.value));}
async function copyImport(){if(!await copyText(importText.value))panel.value='copy';}
</script>
<style scoped>
.intake-actions{display:flex;align-items:center;gap:8px;white-space:nowrap;}
.intake-actions button{display:inline-flex;align-items:center;justify-content:center;gap:4px;}
.pending-edit button[type="submit"],.pending-edit>.primary{margin-top:16px;}
</style>
