<template>
  <div class="member-tabs" role="tablist" aria-label="会员管理">
    <button role="tab" :aria-selected="tab==='members'" :class="{primary:tab==='members'}" @click="changeTab('members')">会员名册</button>
    <button v-if="can(state,'manage_members')" role="tab" :aria-selected="tab==='applications'" :class="{primary:tab==='applications'}" @click="changeTab('applications')">入会申请 <span v-if="pendingCount">{{pendingCount}}</span></button>
  </div>
  <MembershipApplications v-if="tab==='applications'" ref="applications" :state="state" @count="pendingCount=$event" @refresh="emit('refresh')"/>
  <div v-show="tab==='members'" class="card">
    <div class="row between">
      <h2>会员名册</h2>
      <button v-if="can(state,'manage_invites')&&can(state,'manage_members')" class="primary" @click="intake.open('import')">批量导入会员</button>
      <button v-if="can(state,'manage_invites')" @click="intake.open('create')">＋ 添加新用户</button>
      <button v-if="can(state,'export_csv')" @click="exportCsv">导出 CSV</button>
      <button v-if="state.role==='admin'" @click="openMigration">换号迁移</button>
      <button v-if="can(state,'manage_members')" @click="openBulk">批量设置年度</button>
    </div>
    <p class="muted">会员通过手机号认领或人工审核入会，身份不设有效期。年度标签每年 1 月 1 日自动滚动，加入年份与会员等级不变。人工审核会员可使用微信身份登录；无手机号时不匹配九宫格年度目标。</p>
    <div class="row">
      <input v-model="search" class="grow" placeholder="搜索昵称 / 编号 / 联系方式"/>
      <select v-model="role" class="filter"><option value="">全部角色</option><option v-for="(label,key) in roles" :key="key" :value="key">{{label}}</option></select>
      <select v-model="status" class="filter"><option value="">全部状态</option><option v-for="(label,key) in statuses" :key="key" :value="key">{{label}}</option></select>
    </div>
    <div class="table-scroll" tabindex="0" role="region" aria-label="会员名册"><table>
      <tr><th>会员编号 / 昵称</th><th>身份</th><th>年度 / 对外标签</th><th>联系方式</th><th>状态</th><th>权益</th><th>操作</th></tr>
      <tr v-for="item in rows" :key="item.userId">
        <td><b>{{item.displayName}}</b><br><small>{{item.memberNo||'—'}}</small></td>
        <td>{{roles[item.role]||item.role}}</td><td>{{item.role==='member'?(item.memberYear||'—'):'不限年度'}}<br><small>{{memberTag(item)}}</small></td>
        <td>{{item.contact||'未绑定手机号'}}<br><small v-if="item.membershipMethod==='MANUAL_REVIEW'">人工审核入会</small></td><td>{{statuses[item.status]||item.status}}</td><td>{{item.rights}}</td>
        <td class="row"><button v-if="can(state,'manage_members')" @click="edit(item)">编辑</button><button v-if="can(state,'manage_roles')" @click="edit(item,true)">角色</button><template v-if="can(state,'manage_members')"><button v-if="item.status==='expired'" class="primary" :disabled="busy" @click="activate(item)">启用身份</button><button v-else class="danger" :disabled="busy" @click="deactivate(item)">停用身份</button></template></td>
      </tr>
    </table></div>
    <p class="muted">显示 {{rows.length}} / {{(state.members||[]).length}} 位会员</p>
    <details v-if="can(state,'view_logs')" class="member-tag-log" style="margin-top:14px"><summary>身份与标签变更记录（最近 {{tagLogs.length}} 条）</summary>
      <div v-for="item in tagLogs" :key="item.id" class="listrow"><span class="grow"><small>{{formatTime(item.createdAt)}} · {{item.actorName||'系统'}} · {{item.action}}</small><br><small>{{logText(item)}}</small></span></div>
      <p v-if="!tagLogs.length" class="muted">暂无变更记录</p>
    </details>
  </div>
  <div v-show="tab==='members'"><MemberIntake ref="intake" :state="state" @refresh="emit('refresh')"/></div>
  <div v-if="migrationOpen" class="drawer-mask" @click.self="closeMigration"><div class="drawer">
    <div class="row between"><h2>换号迁移（保留历史）</h2><button :disabled="busy" @click="closeMigration">关闭</button></div>
    <form @submit.prevent="migrate">
      <p class="muted">本人先用新微信身份完成手机号授权一次。若提示「找不到用户信息」，可继续在这里把旧身份整体迁到新身份。同一微信换手机号可在小程序资料中更新。</p>
      <label>旧手机号（当前名册登记号）</label><input v-model="oldPhone" type="tel" maxlength="24" required/>
      <label>新手机号（本人已授权过）</label><input v-model="newPhone" type="tel" maxlength="24" required/>
      <p class="muted">迁移后：会员编号、角色、加入年份、动态、作业、点评、勋章、生长值、周复盘、通知全部保留；旧微信身份自动失效，审计日志保留原始记录。此操作不可自动撤销，请先核对两个号码。新身份已有业务数据时不会覆盖。</p>
      <button class="primary" :disabled="busy">{{busy?'迁移中…':'确认迁移'}}</button>
    </form>
    <p v-if="error" class="notice" role="alert">{{error}}</p>
  </div></div>
  <div v-if="modal||bulkIds" class="drawer-mask" @click.self="close"><div class="drawer">
    <div class="row between"><h2>{{bulkIds?'批量设置年度':roleMode?'设置角色':'会员资料'}}</h2><button :disabled="busy" @click="close">关闭</button></div>
    <form v-if="bulkIds" @submit.prevent="saveBulk">
      <p class="muted">把当前筛选出的 {{bulkIds.length}} 位会员统一设为指定年度；仅更新有效会员，加入年份与会员等级不变。</p>
      <label>会籍年度</label><select v-model.number="bulkYear"><option v-for="year in years" :key="year" :value="year">{{year}} 年度</option></select>
      <button class="primary" :disabled="busy">{{busy?'保存中…':'应用到 '+bulkIds.length+' 位会员'}}</button>
    </form>
    <form v-else @submit.prevent="save">
      <template v-if="roleMode"><p class="muted">{{modal.displayName}} · {{modal.memberNo||''}}</p><label>角色</label><select v-model="modal.role"><option v-for="(label,key) in roles" :key="key" :value="key">{{label}}</option></select></template>
      <template v-else>
        <label>昵称（改名后历史内容署名同步更新）</label><input v-model="modal.displayName" required/>
        <label>登录手机号</label><input v-model="modal.contact" type="tel" maxlength="24"/>
        <template v-if="modal.role!=='member'"><label>对外呈现标签（{{roles[modal.role]}}专属，最多 24 字）</label><input v-model="modal.customTag" maxlength="48" placeholder="例如：社群主理人 / 操盘手、运营官"/><p class="muted">该标签显示在动态署名、我的页、名册与导出表中；留空则显示角色名。会员等级按加入年份自动计算，不能自定义。</p></template>
        <label>会籍年度（年度标签）</label><input v-model.number="modal.memberYear" type="number" min="2000" max="2100" required/>
        <label>加入年份（年资与等级按此计算）</label><input v-model.number="modal.joinedYear" type="number" min="2000" max="2100" required/>
        <label>状态</label><select v-model="modal.status"><option v-for="(label,key) in statuses" :key="key" :value="key">{{label}}</option></select>
        <label>权益说明</label><textarea v-model="modal.rights"></textarea>
        <p class="muted">这里改手机号只更新名册登记，不会迁移登录身份。真正的换号请用名册上方「换号迁移」，历史内容才会一起过去。</p>
      </template>
      <button class="primary" :disabled="busy">{{busy?'保存中…':roleMode?'保存角色':'保存'}}</button>
    </form>
    <p v-if="error" class="notice" role="alert">{{error}}</p>
  </div></div>
</template>
<script setup>
import {ref,computed,onMounted,watch} from 'vue';
import {useRoute} from 'vue-router';
import api from '../api';
import {can} from '../permissions';
import {roles,statuses,yearOptions,downloadText} from '../member-roster';
import MemberIntake from './MemberIntake.vue';
import MembershipApplications from './MembershipApplications.vue';
const props=defineProps({state:{type:Object,default:()=>({})},viewYear:Number}),emit=defineEmits(['refresh']),route=useRoute();
const intake=ref(null),search=ref(''),role=ref(''),status=ref(''),modal=ref(null),roleMode=ref(false),busy=ref(false),error=ref('');
const tab=ref('members'),applications=ref(null),pendingCount=ref(props.state.membershipApplicationCount||0);
watch(()=>props.state.membershipApplicationCount,value=>{pendingCount.value=value||0;});
function changeTab(next){if(applications.value&&!applications.value.canClose())return;tab.value=next;}
defineExpose({refreshData:()=>applications.value?.refreshData()});
const bulkIds=ref(null),bulkYear=ref(new Date().getFullYear()),years=computed(()=>yearOptions(props.state));
const migrationOpen=ref(false),oldPhone=ref(''),newPhone=ref('');
const rows=computed(()=>(props.state.members||[]).filter(item=>(!search.value||[item.displayName,item.memberNo,item.contact,item.rights].join('').includes(search.value.trim()))&&(!props.viewYear||item.role!=='member'||Number(item.memberYear)===props.viewYear)&&(!role.value||item.role===role.value)&&(!status.value||item.status===status.value)));
const tagLogs=computed(()=>(props.state.logs||[]).filter(item=>['set_my_tag','save_member','migrate_contact','bulk_year','export_csv','roll_member_year'].includes(item.action)).slice(0,10));
function memberTag(item){return item.role!=='member'?item.displayTag||item.customTag||roles[item.role]:'第 '+(item.memberTier?.years||Math.max(1,new Date().getFullYear()-(item.joinedYear||new Date().getFullYear())+1))+' 年 · '+(item.displayTag||item.memberTier?.label||'萌新会员');}
function formatTime(value){return value?String(value).slice(0,16).replace('T',' '):'';}
function logText(item){let detail=item.detail||{};if(typeof detail==='string'){try{detail=JSON.parse(detail);}catch{detail={};}}return detail.custom_tag!=null?'标签：'+detail.custom_tag:detail.old_contact?'换号：'+detail.old_contact+' → '+detail.new_contact:detail.year?'年度：'+detail.year+'（'+(detail.rows||0)+' 人）':detail.kind?'导出：'+detail.kind:'年度自动滚动 / 资料编辑';}
function edit(item,roleOnly=false){error.value='';roleMode.value=roleOnly;modal.value={...item,user_id:item.userId,memberYear:item.memberYear||props.state.meta?.currentYear||new Date().getFullYear(),joinedYear:item.joinedYear||item.memberYear||new Date().getFullYear()};}
function close(){if(!busy.value){modal.value=null;bulkIds.value=null;error.value='';}}
async function save(){if(busy.value)return;busy.value=true;error.value='';try{await api.post(roleMode.value?'/admin/members/role':'/admin/members',roleMode.value?{userId:modal.value.user_id,role:modal.value.role}:modal.value);modal.value=null;emit('refresh');}catch(e){error.value=e.message;}finally{busy.value=false;}}
async function activate(item){if(busy.value||!confirm('确定启用「'+item.displayName+'」的身份吗？将恢复使用权限，原有角色、会员编号和历史内容保持不变。'))return;busy.value=true;try{await api.post('/admin/members',{user_id:item.userId,contact:item.contact,status:'active'});emit('refresh');}catch(e){alert(e.message);}finally{busy.value=false;}}
async function deactivate(item){if(busy.value||!confirm('确定停用「'+item.displayName+'」的会员身份吗？历史内容会保留；如果只是换号，请使用换号迁移。'))return;busy.value=true;try{await api.post('/admin/members/'+encodeURIComponent(item.userId)+'/deactivate');emit('refresh');}catch(e){alert(e.message);}finally{busy.value=false;}}
async function exportCsv(){try{const result=await api.post('/admin/export-csv',{kind:'members',year:props.viewYear||null});downloadText(result.filename,result.csv);emit('refresh');}catch(e){alert(e.message);}}
function openBulk(){if(!rows.value.length)return alert('当前筛选结果为空');error.value='';bulkIds.value=rows.value.filter(item=>item.role==='member').map(item=>item.userId);if(!bulkIds.value.length){bulkIds.value=null;return alert('当前筛选结果中没有会员');}bulkYear.value=props.viewYear||props.state.meta?.currentYear||new Date().getFullYear();}
async function saveBulk(){if(busy.value||!confirm('把 '+bulkIds.value.length+' 位会员统一设为 '+bulkYear.value+' 年度？加入年份和等级不变。'))return;busy.value=true;error.value='';try{const result=await api.post('/admin/members/bulk-year',{year:bulkYear.value,userIds:bulkIds.value});bulkIds.value=null;emit('refresh');alert('已更新 '+result.rows+' 位会员的年度标签');}catch(e){error.value=e.message;}finally{busy.value=false;}}
function openMigration(){error.value='';oldPhone.value='';newPhone.value='';migrationOpen.value=true;}
function closeMigration(){if(!busy.value){migrationOpen.value=false;error.value='';}}
async function migrate(){
  if(busy.value)return;error.value='';
  if(!confirm('确认把 '+oldPhone.value+' 的全部历史迁移到 '+newPhone.value+' 吗？'))return;busy.value=true;
  try{const result=await api.post('/admin/members/migrate-contact',{oldPhone:oldPhone.value,newPhone:newPhone.value});
    if(!result.ok)throw new Error(result.reason==='new_phone_not_signed_in'?'新手机号还没有完成微信手机号授权，请本人先授权一次，再回来迁移。':'迁移未完成，请核对两个号码后重试。');
    migrationOpen.value=false;emit('refresh');alert('迁移完成：'+result.name+'（'+result.member_no+'）的历史已保留到新号码 '+result.contact+'。请本人用新微信重新打开小程序。');
  }catch(e){error.value=e.message;}finally{busy.value=false;}
}
onMounted(()=>{if(route.query.create)intake.value.open('create');else if(route.query.import)intake.value.open('import');});
</script>
<style scoped>
.member-tabs{display:flex;gap:8px;margin-bottom:18px;flex-wrap:wrap}.member-tabs span{margin-left:6px}
.member-tag-log{background:var(--gcw-legacy-ffffff, #fff);border:1px solid var(--line);border-radius:13px;padding:22px;margin-bottom:16px}
</style>
