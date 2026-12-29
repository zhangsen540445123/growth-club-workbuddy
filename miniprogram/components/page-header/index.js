Component({behaviors:[require('../../behaviors/appearance')],
  properties:{title:{type:String,value:'成长会'},memberTools:{type:Boolean,value:true},year:{type:Number,value:0},score:{type:Number,value:0},unread:{type:Boolean,value:false}},
  data:{platformHeight:44,currentYear:new Date().getFullYear()},
  lifetimes:{
    attached:function(){const info=wx.getWindowInfo?wx.getWindowInfo():wx.getSystemInfoSync();this.setData({platformHeight:(info.statusBarHeight||0)+44});this.updateCurrentYear();},
    detached:function(){this.clearYearTimer();}
  },
  pageLifetimes:{
    show:function(){this.updateCurrentYear();},
    hide:function(){this.clearYearTimer();}
  },
  methods:{
    updateCurrentYear:function(){
      this.clearYearTimer();
      const now=new Date(),year=now.getFullYear();
      this.setData({currentYear:year});
      const nextDay=new Date(year,now.getMonth(),now.getDate()+1);
      this.yearTimer=setTimeout(()=>this.updateCurrentYear(),nextDay.getTime()-now.getTime());
    },
    clearYearTimer:function(){clearTimeout(this.yearTimer);this.yearTimer=null;},
    growth:function(){this.triggerEvent('growth');},search:function(){this.triggerEvent('search');},notifications:function(){this.triggerEvent('notifications');}
  }
});
