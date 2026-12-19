import axios from 'axios';
const api=axios.create({baseURL:'/api',timeout:30000});
api.interceptors.request.use(function(config){const token=localStorage.getItem('gcw_admin_token');if(token)config.headers.Authorization='Bearer '+token;return config;});
api.interceptors.response.use(function(res){const body=res.data||{};if(body.code===200)return body.data;const e=new Error(body.message||'请求失败');e.code=body.errorCode;return Promise.reject(e);},function(err){const body=(err.response&&err.response.data)||{};const e=new Error(body.message||'网络连接失败，请检查网络后重试。');e.code=body.errorCode;e.status=err.response&&err.response.status;if(e.status===401){localStorage.removeItem('gcw_admin_token');if(location.hash.indexOf('/login')<0)location.hash='#/login';}return Promise.reject(e);});
export default api;
