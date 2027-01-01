const memberUi=require('../../behaviors/member-ui');const {request}=require('../../services/request');const {toast}=require('../../utils/errorMap');const share=require('../../utils/native-share');
Page({
  behaviors:[require('../../behaviors/appearance'),memberUi],
  onShareAppMessage:function(){return share.list('course');},
  onPullDownRefresh:function(){return this.pullDownRefresh();},
  data:{pageKey:'courses',selectedMonth:0,months:[1,2,3,4,5,6,7,8,9,10,11,12],courses:[],monthTitle:'',monthDone:0,monthProgress:0,monthDoneTasks:0,courseSummary:''},
  onShow:function(){share.enable(false);const tb=this.getTabBar&&this.getTabBar();if(tb)tb.setData({selected:'courses'});if(getApp().globalData.courseMonth){this.setData({selectedMonth:getApp().globalData.courseMonth});delete getApp().globalData.courseMonth;}this.loadMember();},
  applyState:function(){this.updateMonth();},
  updateMonth:function(){
    const m=this.data.selectedMonth||this.data.month;
    const courses=(this.data.allCourses||[]).filter(function(c){return Number(c.month)===m;});
    const done=this.data.doneMap||{},n=courses.filter(function(c){return done[c.id]||c.learned||c.videoCompleted;}).length;
    const works=courses.reduce(function(total,c){return total+(Number(c.doneTasks)||0);},0);
    const s=(this.data.state||{}).courseStats||{},lastTitle=courses.some(function(c){return c.title===s.lastTitle;})?s.lastTitle:'';
    this.setData({
      selectedMonth:m,courses:courses,monthTitle:this.data.monthTitles[m]||m+'月 · 学习安排',
      monthDone:n,monthProgress:courses.length?n/courses.length*100:0,monthDoneTasks:works,
      courseSummary:'本月 '+courses.length+' 项课程 · 已学 '+n+' 项 · 我已提交 '+works+' 份打卡'+(lastTitle?' · 上次学到「'+lastTitle+'」':'')
    });
  },
  changeMonth:function(e){this.setData({selectedMonth:Number(e.currentTarget.dataset.month)});this.updateMonth();},
  firstMonth:function(){this.setData({selectedMonth:Number(this.data.allCourses[0].month)});this.updateMonth();},
  openCourse:function(e){wx.navigateTo({url:'/pages/course-detail/course-detail?id='+e.currentTarget.dataset.id});},
  toggleDone:function(e){const id=e.currentTarget.dataset.id,that=this;request('/member/courses/mark',{method:'POST',data:{courseId:id,completed:!this.data.doneMap[id]}}).then(function(r){that.showReward(r);that.refresh();}).catch(toast);}
});
