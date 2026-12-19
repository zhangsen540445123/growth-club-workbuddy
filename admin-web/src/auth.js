import { reactive } from 'vue';import api from './api';
export const auth=reactive({token:localStorage.getItem('gcw_admin_token')||'',admin:JSON.parse(localStorage.getItem('gcw_admin_user')||'null'),state:null});
export async function login(username,password){const r=await api.post('/admin/auth/login',{username,password});auth.token=r.token;auth.admin=r.admin;localStorage.setItem('gcw_admin_token',r.token);localStorage.setItem('gcw_admin_user',JSON.stringify(r.admin));return r;}
export function logout(){auth.token='';auth.admin=null;auth.state=null;localStorage.removeItem('gcw_admin_token');localStorage.removeItem('gcw_admin_user');}
