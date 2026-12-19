Component({
  properties:{show:{type:Boolean,value:false}},
  data:{items:[{key:'assignment',label:'作业打卡',icon:'▣',desc:'记录课程作业与行动'},{key:'review',label:'周复盘',icon:'✎',desc:'回看一周，留下下一步'},{key:'question',label:'提问答疑',icon:'?',desc:'把真实困惑交给团队'},{key:'post',label:'发布动态',icon:'✦',desc:'分享今天的一点收获'},{key:'goodnews',label:'我要报喜',icon:'♡',desc:'把好事分享给伙伴们'}]},
  methods:{noop:function(){},close:function(){this.triggerEvent('close');},pick:function(e){this.triggerEvent('select',{key:e.currentTarget.dataset.key});this.triggerEvent('close');}}
});