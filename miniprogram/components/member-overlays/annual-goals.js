const {request,getToken}=require('../../services/request');
const {toast}=require('../../utils/errorMap');
const KEYS=['study','experience','relax','family','core','work','social','finance','health'];
function nine(value){return KEYS.map(function(_,i){return Array.isArray(value)&&typeof value[i]==='string'?value[i]:'';});}
function owner(state){const p=(state||{}).profile||{};return p.userId||p.user_id||'';}
function cells(local,remote){return KEYS.map(function(key,i){const value=local[i]||'',found=(remote||[]).find(function(c){return c.key===key;})||{},goals=Array.isArray(found.goals)?found.goals:[];return {key:key,text:value.trim()?value:'',goals:value.trim()?[]:goals,empty:!value.trim()&&!goals.length};});}
function notice(status){return {no_phone:'尚未登记有效手机号，暂无法加载外部目标。',no_match:'未找到对应的年度目标账号。',no_goals:'当前年度暂无外部目标。',not_configured:'外部目标暂时无法加载。',auth_failed:'外部目标暂时无法加载。',unavailable:'外部目标暂时无法加载。',timeout:'外部目标暂时无法加载。',busy:'外部目标暂时无法加载。',invalid_response:'外部目标暂时无法加载。'}[status]||'';}
module.exports=Behavior({
  data:{goalsYear:0,goalsEditing:false,goalCells:[],goalsLoading:false,goalsNotice:'',goalsRetry:false,goalDetail:null,goalsYearChanged:false},
  lifetimes:{detached:function(){this.annualSequence=(this.annualSequence||0)+1;}},
  observers:{
    screen:function(screen){if(screen!=='goals'){this.annualSequence=(this.annualSequence||0)+1;this.setData({goalDetail:null,goalsEditing:false,goalsLoading:false});}},
    state:function(state){const id=owner(state);if(this.annualOwner!==undefined&&this.annualOwner!==id){this.annualSequence=(this.annualSequence||0)+1;this.annualRemote=[];this.setData({goals:[],goalCells:[],goalDetail:null,goalsNotice:'',goalsEditing:false});if(id&&this.data.screen==='goals')this.openAnnualGoals();}this.annualOwner=id;}
  },
  methods:{
    openAnnualGoals:function(){
      const state=this.data.state||{},local=nine(state.goals),year=Number(state.goalsYear||(state.meta||{}).currentYear||0);
      this.annualSequence=(this.annualSequence||0)+1;
      this.annualRemote=[];
      this.setData({goals:local,goalsYear:year,goalCells:cells(local,[]),goalsEditing:false,goalsLoading:false,saving:false,goalDetail:null,goalsYearChanged:false});
      return this.loadAnnualGoals();
    },
    loadAnnualGoals:function(){
      if(this.data.goalsEditing||this.data.goalsLoading)return Promise.resolve();
      const that=this,sequence=this.annualSequence=(this.annualSequence||0)+1,token=getToken(),id=owner(this.data.state);
      this.setData({goalsLoading:true,goalsNotice:'',goalsRetry:false});
      function current(){return sequence===that.annualSequence&&that.data.screen==='goals'&&token===getToken()&&id===owner(that.data.state)&&!that.data.goalsEditing;}
      return request('/member/annual-goals',{timeout:8000}).then(function(result){
        if(!current())return;
        const local=nine(result.localGoals);that.annualRemote=result.cells||[];
        that.setData({goals:local,goalsYear:Number(result.year)||0,goalCells:cells(local,that.annualRemote),goalsNotice:notice(result.remoteStatus),goalsRetry:['ok','disabled','no_phone','no_match','no_goals'].indexOf(result.remoteStatus)<0});
      }).catch(function(){if(current())that.setData({goalsNotice:'外部目标暂时无法加载。',goalsRetry:true});}).then(function(){if(current())that.setData({goalsLoading:false});});
    },
    beginGoalEdit:function(){this.annualSequence=(this.annualSequence||0)+1;this.setData({goalsEditing:true,goalsLoading:false,goalDetail:null,goalsNotice:'',goalsRetry:false});},
    cancelGoalEdit:function(){if(!this.data.saving)return this.openAnnualGoals();},
    openGoalDetail:function(e){const i=Number(e.currentTarget.dataset.i);this.setData({goalDetail:{label:this.data.goalLabels[i],cell:this.data.goalCells[i]}});},
    closeGoalDetail:function(){this.setData({goalDetail:null});},
    saveAnnualGoals:function(){
      if(this.data.saving||!this.data.goalsEditing)return;
      if(!this.data.goalsYear)return toast('请重新打开九宫格后再保存。');
      const that=this,sequence=this.annualSequence,token=getToken(),id=owner(this.data.state),value=nine(this.data.goals),year=this.data.goalsYear;
      this.setData({saving:true});
      function current(){return sequence===that.annualSequence&&token===getToken()&&id===owner(that.data.state)&&that.data.screen==='goals';}
      return request('/member/archive',{method:'POST',data:{kind:'goals',value:value,year:year}}).then(function(result){
        if(!current())return;that.triggerEvent('done',result);that.close();toast('已保存');
      }).catch(function(error){if(!current())return;if(error.code==='goals_year_changed')that.setData({goalsYearChanged:true});toast(error);}).then(function(){if(current())that.setData({saving:false});});
    },
    confirmGoalYear:function(){
      const that=this,sequence=this.annualSequence,token=getToken(),id=owner(this.data.state);
      return request('/member/annual-goals',{timeout:8000}).then(function(result){
        if(sequence!==that.annualSequence||token!==getToken()||id!==owner(that.data.state)||!that.data.goalsEditing||that.data.screen!=='goals')return;
        wx.showModal({title:'确认年度',content:'将当前未保存的内容作为 '+result.year+' 年的本地九宫格继续编辑？',success:function(r){if(r.confirm&&sequence===that.annualSequence&&token===getToken()&&id===owner(that.data.state)&&that.data.screen==='goals'&&that.data.goalsEditing)that.setData({goalsYear:Number(result.year),goalsYearChanged:false});}});
      }).catch(toast);
    }
  }
});
