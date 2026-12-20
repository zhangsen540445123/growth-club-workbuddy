<template>
  <div class="card">
    <div class="row between"><h2>员工后台账号</h2><button class="primary" @click="edit()">新增账号</button></div>
    <div class="table-scroll" role="region" aria-label="员工账号" tabindex="0"><table>
      <tr><th>用户名</th><th>姓名</th><th>角色</th><th>状态</th><th>操作</th></tr>
      <tr v-for="row in accounts" :key="row.id"><td>{{row.username}}</td><td>{{row.displayName}}</td><td>{{roles[row.role]||row.role}}</td><td>{{row.status==='active'&&row.profileActive?'有效':'停用或名册已失效'}}</td><td><button v-if="row.linkedProfileUserId" @click="edit(row)">编辑</button><span v-else>独立管理员</span></td></tr>
    </table></div>
    <p v-if="error" class="notice error">{{error}}</p>
  </div>
  <div v-if="form" class="drawer-mask" @click.self="form=null"><form class="drawer" @submit.prevent="save">
    <div class="row between"><h2>{{form.id?'编辑员工账号':'新增员工账号'}}</h2><button type="button" @click="form=null">关闭</button></div>
    <label for="staff-member">名册身份</label><select id="staff-member" v-model="form.linkedProfileUserId" :disabled="!!form.id" required><option value="" disabled>选择员工</option><option v-for="m in staff" :key="m.userId" :value="m.userId">{{m.displayName}} · {{roles[m.role]}}</option></select>
    <label for="staff-username">用户名</label><input id="staff-username" v-model="form.username" :disabled="!!form.id" pattern="[A-Za-z0-9_.\-]{3,64}" autocomplete="off" required/>
    <label for="staff-password">{{form.id?'新密码（留空保持原密码）':'密码'}}</label><input id="staff-password" v-model="form.password" type="password" autocomplete="new-password" minlength="10" maxlength="72" :required="!form.id"/>
    <label for="staff-status">账号状态</label><select id="staff-status" v-model="form.status"><option value="active">有效</option><option value="paused">停用</option></select>
    <button class="primary" :disabled="saving">{{saving?'保存中…':'保存'}}</button><p v-if="formError" class="notice error">{{formError}}</p>
  </form></div>
</template>
<script setup>
import {computed,onMounted,ref} from 'vue';import api from '../api';
const props=defineProps({state:{type:Object,default:()=>({})}}),accounts=ref([]),form=ref(null),error=ref(''),formError=ref(''),saving=ref(false);
const roles={admin:'管理员',operator:'运营',assistant:'助教',member:'会员'};
const staff=computed(()=>(props.state.members||[]).filter(m=>m.role!=='member'));
async function load(){try{accounts.value=await api.get('/admin/staff-accounts');error.value='';}catch(e){error.value=e.message;}}
function edit(row){formError.value='';form.value=row?{id:row.id,linkedProfileUserId:row.linkedProfileUserId,username:row.username,status:row.status,password:''}:{linkedProfileUserId:'',username:'',password:'',status:'active'};}
async function save(){if(saving.value)return;saving.value=true;try{await api.post('/admin/staff-accounts',form.value);form.value=null;await load();}catch(e){formError.value=e.message;}finally{saving.value=false;}}
defineExpose({refreshData:load});onMounted(load);
</script>
