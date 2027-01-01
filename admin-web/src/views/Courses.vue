<template>
  <nav class="course-sections" aria-label="课程与视频"><button v-for="item in sections" :key="item.id" :class="{ primary: section === item.id }" @click="section = item.id">{{ item.title }}</button></nav>
  <VodLibrary v-if="section !== 'courses'" :mode="section" @imported="section = 'tasks'" @select="useVod" />
  <template v-else><p v-if="notice" role="status" class="muted">{{notice}}</p><div class="card">
    <div class="row between"><h2>全年学习旅程</h2><button class="primary" @click="editCourse(null)">＋ 新建课程与作业</button></div>
    <div class="row" style="margin:20px 0"><button v-for="n in 12" :key="n" :class="{primary:month===n}" @click="month=n">{{n}}月</button></div>
    <div class="row"><input v-model="monthTitle" class="grow" placeholder="本月主题"/><button @click="saveMonth">保存月主题</button></div>
  </div>
  <div class="card">
    <div class="table-scroll" tabindex="0" role="region" aria-label="数据表格">
      <table class="course-table"><thead><tr><th>课程 / 作业</th><th>发布状态</th><th>作业记录</th><th>操作</th></tr></thead>
        <tbody><tr v-for="c in courses" :key="c.id" class="course-row"><td><b>{{c.title}}</b><br><small>{{c.description}}</small></td><td data-label="发布状态"><span class="tag">{{c.published?'已发布':'草稿'}}</span><span class="tag">{{c.publicAccess?'公开':'会员专属'}}</span></td><td data-label="作业记录">{{(state.posts||[]).filter(p=>Number(p.task)===Number(c.id)).length}}</td><td class="row course-actions"><button @click="editCourse(c)">编辑</button><button @click="toggle(c)">{{c.published?'下架':'发布'}}</button><button title="删除课程" @click="deleting=c"><Trash2 :size="16"/>删除</button></td></tr><tr v-if="!courses.length"><td colspan="4" class="empty">本月暂无课程，点击新建开始。</td></tr></tbody>
      </table>
    </div>
  </div>
  </template>
  <details v-if="section==='courses'" :open="cleanupOpen" @toggle="cleanupOpen=$event.target.open"><summary>视频清理记录</summary><ContentCleanupList v-if="cleanupOpen"/></details>
  <ContentDeleteDialog v-if="deleting" :endpoint="'/admin/courses/'+deleting.id" @close="deleting=null" @deleted="deleted"/><div v-if="modal" class="drawer-mask" @click.self="close"><div class="drawer">
    <div class="row between"><h2>配置课程与作业</h2><button :disabled="saving" @click="close">关闭</button></div>
    <label>课程名称</label><input v-model="modal.title"/>
    <label>所属月份</label><select v-model.number="modal.month"><option v-for="n in 12" :key="n" :value="n">{{n}}月</option></select>
    <CourseVideo v-model="video"/>
    <label class="row"><input v-model="modal.publicAccess" type="checkbox"/>公开课程（无需登录即可浏览及观看）</label>
    <label>课程说明</label><textarea v-model="modal.description"></textarea>
    <label>课后作业要求</label><AssignmentEditor v-model="modal.assignmentHtml" :plain-text="modal.assignment||''"/>
    <label>作业附件</label><CourseAttachments v-model="modal.attachments" :disabled="saving" @busy="uploading=$event"/>
    <label>排序（数字越小越靠前，会员端课程列表同序）</label><input v-model.number="modal.sort_order" type="number"/>
    <div class="row" style="margin-top:20px"><button :disabled="saving||uploading" @click="save(false)">保存草稿</button><button class="primary" :disabled="saving||uploading" @click="save(true)">{{saving?'保存中…':'保存并发布'}}</button></div>
    <p class="muted" style="margin-top:12px">发布后会员前台的月份列表与打卡入口同步显示；所属年度为顶部选择的年度。</p>
  </div></div>
</template>
<script setup>
import {ref,computed,watch} from 'vue';
import api from '../api';
import CourseVideo from '../components/CourseVideo.vue';
import AssignmentEditor from '../components/AssignmentEditor.vue';
import CourseAttachments from '../components/CourseAttachments.vue';
import ContentDeleteDialog from '../components/ContentDeleteDialog.vue';
import ContentCleanupList from '../components/ContentCleanupList.vue';
import { Trash2 } from '@lucide/vue';
import VodLibrary from '../components/VodLibrary.vue';
const sections=[{id:'courses',title:'课程与作业'},{id:'recordings',title:'腾讯会议录像'},{id:'tasks',title:'导入任务'},{id:'assets',title:'VOD 视频资源'}];
const section=ref('courses'),uploading=ref(false);
const deleting=ref(null),notice=ref(''),cleanupOpen=ref(false);
function deleted(result){deleting.value=null;notice.value=result.cleanupState==='PENDING'?'课程已删除，视频正在后台清理。':'课程已删除。';cleanupOpen.value=result.cleanupState==='PENDING';emit('refresh');}
const props=defineProps({state:{type:Object,default:()=>({})},viewYear:Number});
const emit=defineEmits(['refresh']);
const month=ref(props.state?.meta?.currentMonth||new Date().getMonth()+1),monthTitle=ref(''),modal=ref(null),saving=ref(false),video=ref({});
const courses=computed(()=>(props.state.courses||[]).filter(c=>Number(c.year)===Number(props.viewYear)&&Number(c.month)===month.value));
watch(()=>[props.state,props.viewYear,month.value],()=>{monthTitle.value=(props.state.monthThemes||[]).find(m=>Number(m.year)===Number(props.viewYear)&&Number(m.month)===month.value)?.title||'';},{immediate:true});
function editCourse(c){
  video.value={sourceType:c?.sourceType||'NONE',url:c?.url||c?.videoUrl||'',mediaAssetId:c?.mediaAssetId||null,vodAssetId:c?.vodAssetId||null,vodDownloadAllowed:!!c?.vodDownloadAllowed,videoUnavailableReason:c?.videoUnavailableReason||''};
  modal.value=c?{...c,publicAccess:!!c.publicAccess,attachments:c.attachments||[],sort_order:c.sort_order??c.sortOrder??0}:{title:'',year:props.viewYear,month:month.value,description:'',assignment:'',assignmentHtml:'',publicAccess:false,attachments:[],sort_order:0};
}
function useVod(asset){editCourse(null);video.value={sourceType:'VOD',vodAssetId:asset.id,vodDownloadAllowed:false};}
function close(){if(!saving.value&&!uploading.value)modal.value=null;}
async function save(published){
  if(saving.value||uploading.value)return;saving.value=true;
  try{await api.post('/admin/courses',{...modal.value,...video.value,year:props.viewYear,published});modal.value=null;emit('refresh');}
  catch(e){alert(e.message);}finally{saving.value=false;}
}
async function toggle(c){try{await api.post('/admin/courses/'+c.id+'/publish',{published:!c.published});emit('refresh');}catch(e){alert(e.message);}}
async function saveMonth(){try{await api.post('/admin/month-themes',{year:props.viewYear,month:month.value,title:monthTitle.value,published:true});emit('refresh');}catch(e){alert(e.message);}}
</script>
<style scoped>
.course-actions{flex-wrap:wrap;gap:8px}.course-actions button{display:inline-flex;align-items:center;gap:5px;min-height:44px}.course-sections{display:flex;gap:8px;flex-wrap:wrap;margin-bottom:16px}.course-sections button{min-height:40px}
@media(max-width:767px){.course-table,.course-table tbody,.course-table tr,.course-table td{display:block;width:100%;min-width:0}.course-table thead{display:none}.course-row{padding:12px 0;border-bottom:1px solid var(--line)}.course-table td{padding:6px 0;border:0;white-space:normal;overflow-wrap:anywhere}.course-table td[data-label]::before{content:attr(data-label);display:inline-block;min-width:72px;color:var(--sage);font-size:13px}.course-table td.course-actions{display:flex;padding-top:10px}.course-table td small{line-height:1.7}.course-sections{display:grid;grid-template-columns:1fr 1fr}.course-sections button{padding:10px 6px;font-size:13px}}
</style>
