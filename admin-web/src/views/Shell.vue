<template>
  <div class="admin-layout" @keydown.esc="closeNavigation">
    <header class="mobile-toolbar" :inert="isMobile && navigationOpen">
      <button ref="menuButton" class="icon-button" aria-label="打开导航" title="打开导航" aria-controls="admin-navigation" :aria-expanded="navigationOpen" @click="openNavigation"><Menu :size="22"/></button>
      <strong>只管去做成长会</strong>
    </header>
    <div v-if="isMobile && navigationOpen" class="mobile-nav-backdrop" aria-hidden="true" @click="closeNavigation"></div>
    <aside id="admin-navigation" ref="navigationPanel" :class="{'nav-open':navigationOpen}" :inert="isMobile && !navigationOpen" :aria-hidden="isMobile && !navigationOpen ? 'true' : undefined" :role="isMobile && navigationOpen ? 'dialog' : undefined" :aria-modal="isMobile && navigationOpen ? 'true' : undefined" aria-label="管理导航" @keydown="trapNavigationFocus">
      <button ref="closeButton" class="mobile-nav-close" aria-label="关闭导航" title="关闭导航" @click="closeNavigation"><X :size="22"/></button>
      <div class="brand"><i>芽</i><div><b>只管去做成长会</b><br><small>{{currentYear}} · 运营管理台</small></div></div>
      <div id="nav">
        <template v-for="g in visibleGroups" :key="g[0]">
          <div class="section">{{g[0]}}</div>
          <router-link v-for="x in g[1]" :key="x[1]" :to="x[1]" custom v-slot="{navigate}"><button class="nav" :class="{active:route.path===x[1]}" style="width:100%" @click="navigate">{{x[0]}}</button></router-link>
        </template>
        <div class="section">当前身份</div>
        <p class="muted" style="padding:0 12px;font-size:12px">{{auth.admin?.displayName||auth.state?.profile?.displayName||'管理员'}} · {{roleLabel}}<br v-if="auth.state?.profile?.memberNo"/>{{auth.state?.profile?.memberNo}}</p>
        <div style="padding:0 12px;margin:8px 0"><small>查看年度</small><select v-model.number="viewYear" class="filter" style="width:100%"><option :value="0">当前年度（{{currentYear}}）</option><option v-for="y in years" :key="y.year" :value="y.year">{{y.year}} · {{y.status==='active'||y.active?'进行中':'已归档'}}</option></select></div>
        <button class="nav" style="width:100%" @click="logout">退出登录 / 切换账号</button>
      </div>
      <div class="bottom">独立会员社区 V2.2<br>云端数据 · 运营测试版</div>
    </aside>
    <main class="admin-main" :inert="isMobile && navigationOpen" @input.capture="markEditing">
      <div class="top"><div><small>成长会 / 运营工作台</small><h1 id="title">{{title}}</h1></div><div class="row"><a v-if="auth.state?.config?.memberUrl" :href="auth.state.config.memberUrl" target="_blank" rel="noopener">打开会员前台 ↗</a><button v-if="can(auth.state,'export_backup')" @click="exportData">导出云端数据</button></div></div>
      <div v-if="error" class="notice error">{{error}}</div>
      <router-view v-if="canVisit(auth.state,route.path)" :key="route.fullPath" v-slot="{Component}"><component :is="Component" ref="activeView" :state="auth.state||{}" :view-year="['/posts','/community','/stats','/members'].includes(route.path)?viewYear||undefined:viewYear||currentYear" @refresh="refresh"/></router-view>
      <p v-else class="notice">{{auth.state?'当前身份没有此页面的权限。':'正在读取身份…'}}</p>
    </main>
  </div>
</template>
<script setup>
import {computed,ref,onMounted,onBeforeUnmount,nextTick,watch} from 'vue';import {Menu,X} from '@lucide/vue';import {useRoute} from 'vue-router';import {auth,logout as doLogout} from '../auth';import api from '../api';
import {createPoller} from '../polling';
import {can,canVisit} from '../permissions';
const route=useRoute(),error=ref(''),viewYear=ref(0);
const activeView=ref(null);let editing=false,refreshTask;
const visibleGroups=computed(()=>groups.map(g=>[g[0],g[1].filter(item=>canVisit(auth.state,item[1]))]).filter(g=>g[1].length));
function markEditing(){if(['/rules','/coach','/group'].includes(route.path))editing=true;}
watch(()=>route.fullPath,()=>{editing=false;});
function canPoll(){return !document.hidden&&!editing&&!document.querySelector('.drawer-mask')&&!document.activeElement?.matches('input,textarea,select');}
const poller=createPoller(async()=>{const view=activeView.value;await loadState(true);if(canPoll()&&view===activeView.value)await view?.refreshData?.();},canPoll);
function visibilityChanged(){if(document.hidden)poller.stop();else poller.start();}
onMounted(()=>{document.addEventListener('visibilitychange',visibilityChanged);visibilityChanged();});
onBeforeUnmount(()=>{poller.stop();document.removeEventListener('visibilitychange',visibilityChanged);});
const media=window.matchMedia('(max-width:767px)'),isMobile=ref(media.matches),navigationOpen=ref(false),menuButton=ref(null),closeButton=ref(null),navigationPanel=ref(null);
let savedOverflow;
async function openNavigation(){navigationOpen.value=true;await nextTick();closeButton.value?.focus();}
function closeNavigation(){const wasOpen=navigationOpen.value;navigationOpen.value=false;if(wasOpen&&isMobile.value)nextTick(()=>menuButton.value?.focus());}
function onViewportChange(event){isMobile.value=event.matches;if(!event.matches)closeNavigation();}
function trapNavigationFocus(event){
  if(!isMobile.value||!navigationOpen.value||event.key!=='Tab')return;
  const elements=[...navigationPanel.value.querySelectorAll('button:not([disabled]),a[href],input,select,[tabindex="0"]')].filter(el=>el.getClientRects().length);
  const first=elements[0],last=elements.at(-1);
  if(event.shiftKey&&document.activeElement===first){event.preventDefault();last?.focus();}
  else if(!event.shiftKey&&document.activeElement===last){event.preventDefault();first?.focus();}
}
watch(()=>route.fullPath,closeNavigation);
watch([navigationOpen,isMobile],([open,mobile])=>{
  if(open&&mobile){if(savedOverflow===undefined)savedOverflow=document.body.style.overflow;document.body.style.overflow='hidden';}
  else if(savedOverflow!==undefined){document.body.style.overflow=savedOverflow;savedOverflow=undefined;}
});
onMounted(()=>media.addEventListener('change',onViewportChange));
onBeforeUnmount(()=>{media.removeEventListener('change',onViewportChange);if(savedOverflow!==undefined)document.body.style.overflow=savedOverflow;});
const groups=[['工作台',[['交付总览','/'],['会员与权益','/members']]],['学习交付',[['课程与作业','/courses'],['作业反馈','/posts'],['成长答疑','/questions'],['作业模板','/templates'],['周复盘模板','/review-questions'],['课程与作业统计','/stats']]],['社区运营',[['动态与报喜','/community'],['通知公告','/notices']]],['陪伴服务',[['悦行教练','/coach'],['目标小组','/group'],['成长反馈','/feedback']]],['系统',[['数据与设置','/system'],['年度管理','/years'],['标签管理','/tags'],['角色权限','/permissions'],['员工后台账号','/staff-accounts'],['生长值规则','/rules'],['成长徽章','/badges'],['外观与皮肤','/appearance'],['操作日志','/logs']]]];
groups.find(g=>g[0]==='社区运营')[1].push(['公开内容','/public-contents']);
const title=computed(()=>groups.flatMap(g=>g[1]).find(x=>x[1]===route.path)?.[0]||'运营工作台'),currentYear=computed(()=>auth.state?.meta?.currentYear||new Date().getFullYear()),years=computed(()=>auth.state?.enums?.yearList||[]),roleLabel=computed(()=>auth.state?.enums?.roleLabels?.[auth.state?.role]||'管理员');
async function loadState(background=false){if(refreshTask)return refreshTask;const token=auth.token;refreshTask=api.get('/admin/state').then(state=>{if(auth.token===token&&(!background||canPoll()))auth.state=state;}).finally(()=>{refreshTask=null;});return refreshTask;}
async function refresh(){editing=false;error.value='';try{await loadState();}catch(e){error.value=e.message||'加载失败';}}async function exportData(){try{const data=await api.get('/admin/export');const url=URL.createObjectURL(new Blob([JSON.stringify(data,null,2)],{type:'application/json'}));const a=document.createElement('a');a.href=url;a.download='growth-club-workbuddy-backup-'+new Date().toISOString().slice(0,10)+'.json';a.click();URL.revokeObjectURL(url);}catch(e){error.value=e.message||'导出失败';}}function logout(){poller.stop();doLogout();location.hash='#/login';}onMounted(refresh);
</script>
