<template>
  <div class="login-page">
    <div class="login-content">
      <div class="login-brand">只管去做 · 成长会</div>
      <h1>用户名密码登录</h1>
      <p class="login-description">使用后台账号的用户名和密码登录</p>
      <form class="login-form" @submit.prevent="submit">
        <label for="admin-username">用户名</label>
        <input id="admin-username" v-model="username" autocomplete="username" placeholder="请输入管理员用户名"/>
        <label for="admin-password" class="login-password-label">密码</label>
        <input id="admin-password" v-model="password" type="password" autocomplete="current-password" placeholder="请输入密码"/>
        <button class="primary" type="submit" :disabled="busy">{{busy?'登录中…':'登录'}}</button>
      </form>
      <p class="login-error" role="alert">{{error}}</p>
    </div>
  </div>
</template>
<script setup>import {ref} from 'vue';import {useRouter} from 'vue-router';import {login} from '../auth';const router=useRouter(),username=ref(''),password=ref(''),error=ref(''),busy=ref(false);async function submit(){error.value='';if(!username.value.trim()||!password.value){error.value='请输入用户名和密码。';return;}busy.value=true;try{await login(username.value.trim(),password.value);router.replace('/');}catch(e){error.value=e.message||'登录失败';}finally{busy.value=false;}}</script>
<style scoped>
.login-page{position:fixed;inset:0;overflow:auto;background:var(--gcw-legacy-f8f8f2, #f8f8f2);padding:28px 18px;font:15px/1.6 -apple-system,BlinkMacSystemFont,"PingFang SC","Microsoft YaHei",sans-serif;color:var(--gcw-legacy-293a2a, #293a2a);letter-spacing:0}
.login-content{max-width:360px;margin:auto;padding-top:8vh}
.login-brand{font-size:11px;color:var(--gcw-legacy-71866a, #71866a)}
h1{font-size:23px;margin:6px 0 4px;color:var(--gcw-legacy-3b5436, #3b5436)}
.login-description{color:var(--gcw-legacy-71866a, #71866a);font-size:13px;margin:0 0 20px}
.login-form{background:var(--gcw-legacy-ffffff, #fff);border:1px solid var(--gcw-legacy-e9ece4, #e9ece4);border-radius:16px;padding:18px}
label{display:block;font-size:13px;color:var(--gcw-legacy-71866a, #71866a);margin:0 0 6px}
.login-password-label{margin-top:18px}
input{width:100%;background:var(--gcw-legacy-ffffff, #fff);border:1px solid var(--gcw-legacy-dce5d6, #dce5d6);border-radius:10px;padding:11px;font-size:16px;box-sizing:border-box}
button{width:100%;margin-top:14px;padding:12px 16px;border:0;border-radius:12px;font-weight:600;min-height:44px;cursor:pointer}
button:disabled{opacity:.6}
.login-error{margin:14px 0 0;font-size:13px;color:var(--gcw-legacy-965e50, #965e50);min-height:20px;overflow-wrap:anywhere}
</style>
