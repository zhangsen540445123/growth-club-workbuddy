const { ensureLogin } = require('./services/auth');
const identityStore = require('./utils/identityStore');
App({
  globalData:{pendingToken:'',openid:'',state:null,enums:null,ready:false},
  onLaunch:function(){this.globalData.ready=false;},
  login:function(force){const app=this;return ensureLogin(force).then(function(res){if(res&&res.requiresPhone){app.globalData.pendingToken=res.login.pendingToken;app.globalData.openid=res.login.openid;return {requiresPhone:true};}app.globalData.state=res.state;if(res.state)identityStore.cacheState(res.state);app.globalData.ready=true;return res;});},
  refreshState:function(){const app=this;return ensureLogin(false).then(function(res){app.globalData.state=res.state||app.globalData.state;if(res.state)identityStore.cacheState(res.state);return app.globalData.state;});},
  logout:function(){const {setToken}=require('./services/request');setToken('');identityStore.clearAll();this.globalData.state=null;this.globalData.ready=false;}
});
