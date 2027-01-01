const {toast}=require('./errorMap');

const TARGET={appId:'wxd3578c75e67172b3',path:'pages/goals/goals',envVersion:'release'};
let opening=false;

function openGoalsMiniProgram(){
  if(opening)return;
  if(typeof wx.navigateToMiniProgram!=='function')return toast('当前微信版本不支持打开目标小程序，请升级微信后重试。');
  opening=true;
  function fail(error){
    opening=false;
    if(/cancel|deny|取消|拒绝/i.test(String(error&&error.errMsg||'')))return;
    toast('暂时无法打开目标小程序，请稍后重试。');
  }
  try{
    // Launch directly from the tap handler; each mini program keeps its own session.
    wx.navigateToMiniProgram(Object.assign({},TARGET,{success:function(){opening=false;},fail:fail}));
  }catch(error){fail(error);}
}

module.exports={openGoalsMiniProgram};
