Component({behaviors:[require('../../behaviors/appearance')],
  properties:{state:{type:Object,value:{}},suppressed:{type:Boolean,value:false}},
  data:{course:null,visible:false,seconds:0},
  observers:{state:function(state){
    const st=state||{},c=st.continueCourse,uid=(st.profile||{}).userId||'';
    this.dismissKey='gcw.continue.dismiss:'+uid;
    let dismissed='';try{dismissed=wx.getStorageSync(this.dismissKey)||'';}catch(e){}
    this.setData({course:c||null,seconds:c?Math.round(Number(c.position)||0):0,visible:!!(uid&&c&&dismissed!==String(c.id)+':'+String(c.position))});
  }},
  methods:{
    close:function(){const c=this.data.course;if(!c)return;try{wx.setStorageSync(this.dismissKey,String(c.id)+':'+String(c.position));}catch(e){}this.setData({visible:false});},
    open:function(){const c=this.data.course;if(c)wx.navigateTo({url:'/pages/course-detail/course-detail?id='+encodeURIComponent(c.id)+'&play=1'});}
  }
});
