function formatPosition(value){
  const seconds=Number(value);
  let remaining=Number.isFinite(seconds)?Math.max(0,Math.round(seconds)):0;
  const parts=[];
  [[86400,'天'],[3600,'小时'],[60,'分'],[1,'秒']].forEach(function(unit){
    const count=Math.floor(remaining/unit[0]);
    if(count)parts.push(count+unit[1]);
    remaining%=unit[0];
  });
  return parts.join('')||'0秒';
}
Component({behaviors:[require('../../behaviors/appearance')],
  properties:{state:{type:Object,value:{}},suppressed:{type:Boolean,value:false}},
  data:{course:null,visible:false,positionText:'0秒'},
  observers:{state:function(state){
    const st=state||{},c=st.continueCourse,uid=(st.profile||{}).userId||'';
    this.dismissKey='gcw.continue.dismiss:'+uid;
    let dismissed='';try{dismissed=wx.getStorageSync(this.dismissKey)||'';}catch(e){}
    this.setData({course:c||null,positionText:formatPosition(c&&c.position),visible:!!(uid&&c&&dismissed!==String(c.id)+':'+String(c.position))});
  }},
  methods:{
    close:function(){const c=this.data.course;if(!c)return;try{wx.setStorageSync(this.dismissKey,String(c.id)+':'+String(c.position));}catch(e){}this.setData({visible:false});},
    open:function(){const c=this.data.course;if(c)wx.navigateTo({url:'/pages/course-detail/course-detail?id='+encodeURIComponent(c.id)+'&play=1'});}
  }
});
