<template>
  <section class="card applications">
    <div class="row between"><h2>人工入会申请</h2><button :disabled="loading" @click="load"><RefreshCw :size="16"/>刷新</button></div>
    <form class="row filters" @submit.prevent="page=1;load()">
      <input v-model="search" class="grow" placeholder="搜索申请人姓名" aria-label="搜索申请人姓名"/>
      <select v-model="status" aria-label="申请状态" @change="page=1;load()"><option value="">全部状态</option><option v-for="(label,key) in labels" :key="key" :value="key">{{label}}</option></select>
      <button type="submit"><Search :size="16"/>查询</button>
    </form>
    <p v-if="error" class="notice" role="alert">{{error}}</p>
    <div v-if="items.length" class="table-scroll" tabindex="0" role="region" aria-label="人工入会申请列表"><table>
      <thead><tr><th>申请人</th><th>状态</th><th>提交时间</th><th>操作</th></tr></thead>
      <tbody><tr v-for="item in items" :key="item.id"><td>{{item.displayName}}</td><td><span class="status">{{labels[item.status]}}</span></td><td>{{time(item.createdAt)}}</td><td><button @click="open(item.id)">{{item.status==='PENDING'?'审核':'查看'}}</button></td></tr></tbody>
    </table></div>
    <p v-else class="empty">{{loading?'正在读取申请…':'暂无符合条件的申请'}}</p>
    <div class="row between pagination"><small>共 {{total}} 条</small><div class="row"><button :disabled="loading||page===1" @click="page--;load()" aria-label="上一页" title="上一页"><ChevronLeft :size="18"/></button><span>{{page}} / {{Math.max(1,Math.ceil(total/20))}}</span><button :disabled="loading||page*20>=total" @click="page++;load()" aria-label="下一页" title="下一页"><ChevronRight :size="18"/></button></div></div>
  </section>
  <div v-if="detail" class="drawer-mask" @click.self="close"><section class="drawer application-drawer" role="dialog" aria-modal="true" aria-label="入会申请审核" @keydown.esc="close">
    <div class="row between"><h2>{{detail.displayName}}的入会申请</h2><button :disabled="busy" @click="close" aria-label="关闭审核" title="关闭"><X :size="20"/></button></div>
    <dl class="details"><dt>状态</dt><dd>{{labels[detail.status]}}</dd><dt>申请时间</dt><dd>{{time(detail.createdAt)}}</dd><dt>微信号或邮箱</dt><dd>{{detail.contactHint||'未填写'}}</dd><dt>申请理由</dt><dd class="prose">{{detail.reason}}</dd></dl>
    <p v-if="detail.rejectionReason" class="notice">未通过原因：{{detail.rejectionReason}}</p>
    <p v-if="detail.reviewedAt" class="muted">{{detail.reviewerName||'系统'}} · {{time(detail.reviewedAt)}}{{detail.memberUserId?' · 已关联会员':''}}</p>
    <form v-if="detail.status==='PENDING'" @submit.prevent="review">
      <label>审核结果</label><div class="row decisions"><label><input v-model="decision" type="radio" value="APPROVED"/>通过</label><label><input v-model="decision" type="radio" value="REJECTED"/>不通过</label></div>
      <template v-if="decision==='APPROVED'">
        <label>会员名册</label><select v-model="mode" @change="mode==='existing'&&loadCandidates()"><option value="new">新建普通会员</option><option v-if="can(state,'manage_invites')" value="existing">关联已有待认领名册</option></select>
        <template v-if="mode==='existing'">
          <div class="row candidate-search"><input v-model="candidateSearch" class="grow" placeholder="姓名 / 会员编号" aria-label="搜索待认领名册"/><button type="button" @click="loadCandidates"><Search :size="16"/>搜索</button></div>
          <label>选择待认领会员</label><select v-model="inviteId" required><option value="">请选择</option><option v-for="item in candidates" :key="item.id" :value="item.id">{{item.displayName}} · {{item.memberNo}}</option></select>
          <dl v-if="selected" class="details"><dt>加入年度</dt><dd>{{selected.memberYear}}</dd><dt>小组</dt><dd>{{selected.groupNo||'未分组'}}</dd><dt>权益</dt><dd>{{selected.rights||'未填写'}}</dd></dl>
          <p class="muted">保留所选会员的编号、加入年度、小组和权益。登记手机号不作为申请人已验证手机号。</p>
        </template>
        <template v-else>
          <label for="application-name">会员姓名</label><input id="application-name" v-model="form.displayName" maxlength="30" required/>
          <label for="application-year">加入年度</label><input id="application-year" v-model.number="form.joinedYear" type="number" min="2000" max="2100" required/>
          <label for="application-group">小组</label><select id="application-group" v-model="form.groupNo"><option value="">未分组</option><option v-for="group in state.groups||[]" :key="group.groupNo" :value="group.groupNo">{{group.name||('第 '+group.groupNo+' 组')}}</option></select>
          <label for="application-rights">权益说明</label><textarea id="application-rights" v-model="form.rights" maxlength="512" rows="3"></textarea>
        </template>
      </template>
      <template v-else><label for="application-rejection">不通过原因</label><textarea id="application-rejection" v-model="rejectionReason" maxlength="500" rows="4" required></textarea></template>
      <p v-if="detailError" class="notice" role="alert">{{detailError}}</p>
      <button class="primary review-submit" :disabled="busy||decision==='APPROVED'&&mode==='existing'&&!inviteId"><Check :size="16"/>{{busy?'提交中…':'确认审核'}}</button>
    </form>
    <details v-if="detail.history?.length>1" class="history"><summary>历史申请（{{detail.history.length}}）</summary><div v-for="item in detail.history" :key="item.id" class="history-row"><b>{{labels[item.status]}}</b> · {{time(item.createdAt)}}<p class="prose">{{item.reason}}</p><p v-if="item.rejectionReason" class="muted">{{item.rejectionReason}}</p></div></details>
  </section></div>
</template>
<script setup>
import {computed,onMounted,reactive,ref} from 'vue';
import {RefreshCw,Search,ChevronLeft,ChevronRight,X,Check} from '@lucide/vue';
import api from '../api';
import {can} from '../permissions';
const props=defineProps({state:{type:Object,default:()=>({})}}),emit=defineEmits(['refresh','count']);
const labels={PENDING:'待审核',APPROVED:'已通过',REJECTED:'未通过',WITHDRAWN:'已撤回',CLOSED:'已关闭'};
const items=ref([]),total=ref(0),page=ref(1),status=ref('PENDING'),search=ref(''),loading=ref(false),error=ref('');
const detail=ref(null),busy=ref(false),detailError=ref(''),decision=ref('APPROVED'),mode=ref('new'),rejectionReason=ref(''),inviteId=ref(''),candidates=ref([]),candidateSearch=ref('');
const form=reactive({displayName:'',joinedYear:new Date().getFullYear(),groupNo:'',rights:''});
const selected=computed(()=>candidates.value.find(item=>item.id===inviteId.value));
let loadVersion=0,openVersion=0;
function time(value){return value?String(value).slice(0,16).replace('T',' '):'—';}
async function load(){const version=++loadVersion;loading.value=true;error.value='';try{const result=await api.get('/admin/membership-applications',{params:{status:status.value,search:search.value,page:page.value,size:20}});if(version!==loadVersion)return;items.value=result.items;total.value=result.total;emit('count',result.pendingCount);}catch(e){if(version===loadVersion)error.value=e.message;}finally{if(version===loadVersion)loading.value=false;}}
async function open(id){const version=++openVersion;error.value='';try{const result=await api.get('/admin/membership-applications/'+id);if(version!==openVersion)return;detail.value=result;detailError.value='';decision.value='APPROVED';mode.value='new';rejectionReason.value='';inviteId.value='';candidates.value=[];candidateSearch.value='';Object.assign(form,{displayName:result.displayName,joinedYear:props.state.meta?.currentYear||new Date().getFullYear(),groupNo:'',rights:''});}catch(e){error.value=e.message;}}
function close(){if(!busy.value){openVersion++;detail.value=null;}}
async function loadCandidates(){try{candidates.value=await api.get('/admin/membership-applications/candidates',{params:{search:candidateSearch.value}});}catch(e){detailError.value=e.message;}}
async function review(){if(busy.value)return;busy.value=true;detailError.value='';const data={version:detail.value.version,decision:decision.value};if(decision.value==='REJECTED')data.rejectionReason=rejectionReason.value.trim();else if(mode.value==='existing')data.inviteId=inviteId.value;else Object.assign(data,form,{groupNo:form.groupNo===''?null:form.groupNo});try{await api.post('/admin/membership-applications/'+detail.value.id+'/review',data);detail.value=null;await load();emit('refresh');}catch(e){detailError.value=e.message;if(e.status===409)detailError.value+=' 请关闭并重新打开申请核对最新状态。';}finally{busy.value=false;}}
function canClose(){return !busy.value&&!detail.value;}
defineExpose({refreshData:()=>detail.value?Promise.resolve():load(),canClose});
onMounted(load);
</script>
<style scoped>
.applications button,.application-drawer button{display:inline-flex;align-items:center;justify-content:center;gap:6px}.filters{margin:16px 0}.filters input{min-width:100px}.status{font-size:13px;color:var(--muted);white-space:nowrap}.pagination{margin-top:16px}.application-drawer{box-sizing:border-box;max-width:100%}.application-drawer h2{overflow-wrap:anywhere;font-size:20px}.details{display:grid;grid-template-columns:100px minmax(0,1fr);gap:12px;margin:24px 0}.details dt{color:var(--muted)}.details dd{margin:0;overflow-wrap:anywhere}.prose{white-space:pre-wrap;overflow-wrap:anywhere}.decisions{margin:12px 0 20px}.decisions label{display:flex;gap:8px;align-items:center;margin:0}.decisions input{width:auto}.candidate-search{margin-top:16px}.candidate-search input{min-width:0}.review-submit{margin-top:20px}.history{border-top:1px solid var(--line);margin-top:24px;padding-top:18px}.history-row{padding:14px 0;border-bottom:1px solid var(--line)}.history-row p{margin:8px 0}@media(max-width:600px){.filters{flex-wrap:wrap}.filters .grow{flex-basis:100%}.details{grid-template-columns:80px minmax(0,1fr);gap:10px}.application-drawer h2{font-size:18px}.applications table{min-width:520px}}
</style>
