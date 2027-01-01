const memberUi=require('../../behaviors/member-ui');const model=require('../../utils/ui-model');const {request}=require('../../services/request');const {toast}=require('../../utils/errorMap');
const {playback}=require('../../services/media-playback');
function videoTime(value){value=Math.max(0,Math.floor(Number(value)||0));return Math.floor(value/60)+':'+String(value%60).padStart(2,'0');}
function videoSourceKey(course){const c=course||{},source=c.sourceType||'EXTERNAL';return JSON.stringify([Number(c.id)||0,source,source==='VOD'?c.vodAssetId||'':source==='UPLOAD'?c.mediaAssetId||'':c.url||c.videoUrl||'']);}
Page({behaviors:[require('../../behaviors/appearance'),memberUi],
  onShareAppMessage:function(e){const share=require('../../utils/native-share');return share.postEvent(e,this.data)||share.home();},
  data:{pageKey:'detail',id:0,course:{},assignmentText:'',done:false,myPostId:0,workFilter:'伙伴作业',workTabs:['伙伴作业','精选作业','我的作业'],visiblePosts:[],workCounts:{},videoShow:false,videoPosition:0,videoHeight:150,videoPlaying:false,videoMuted:false,videoFailed:false,videoControlsVisible:true,videoCurrentText:'0:00',videoDurationText:'0:00',videoSeekValue:0,videoMenu:'',videoRate:1,videoRates:[0.25,0.5,0.75,1,1.25,1.5,1.75,2],videoRateScroll:48},
  onLoad:function(q){const postId=Number(q.postId)||0;this.notificationPostId=postId;this.autoPlay=q.play==='1';this.setData({id:Number(q.id)||0,workFilter:postId?'我的作业':'伙伴作业'});},
  onShow:function(){const that=this,turn=this.videoShowTurn=(this.videoShowTurn||0)+1;this.videoPageHidden=false;return Promise.resolve(this.loadMember()).then(function(){if(turn===that.videoShowTurn&&!that.videoPageHidden&&that.data.videoShow)return that.refreshVideoAddress(false);});},
  applyState:function(st){
    const config=st.config||{},c=(config.courses||[]).find((c)=>Number(c.id)===this.data.id)||{},mine=(st.posts||[]).find((p)=>p.name==='我'&&Number(p.task)===this.data.id);
    const templates=(config.templatesByCourse||{})[String(c.id)]||[],extra=templates.map(function(t){return (t.title||'')+(t.prompt?'：'+t.prompt:'');}).filter(Boolean).join('\n\n'),assignment=[c.assignment||c.requirement||'',extra].filter(Boolean).join('\n\n');
    if(videoSourceKey(this.data.course)!==videoSourceKey(c))this.closeVideo();
    this.setData({course:c,assignmentExtra:extra,assignmentText:assignment||'记录本节课的真实思考与行动。',done:!!this.data.doneMap[c.id],myPostId:mine?mine.id:0});
    if((!c.id||c.hasVideo===false||c.sourceType==='NONE'||c.sourceType==='VOD'&&c.videoAvailable===false)&&(this.data.videoShow||this.videoOpening))this.closeVideo();
    this.updatePosts();if(c.id&&this.autoPlay){this.autoPlay=false;this.playVideo();}
  },
  updatePosts:function(){const that=this,posts=model.works(this.data.state.posts,this.data.id,this.data.workFilter),workCounts=model.assignmentCounts(this.data.state,this.data.id);this.setData({visiblePosts:posts,workCounts:workCounts},function(){const id=that.notificationPostId;if(id&&posts.some(function(p){return Number(p.id)===id;})){that.notificationPostId=0;wx.pageScrollTo({selector:'#work-post-'+id,duration:0});}});},
  changeWorkFilter:function(e){this.setData({workFilter:e.currentTarget.dataset.tab});this.updatePosts();},
  back:function(){wx.navigateBack();},
  playVideo:function(){
    const c=this.data.course,that=this;
    if(!c.id||c.hasVideo===false||c.sourceType==='NONE')return toast('课程视频待补充');
    if(c.sourceType==='VOD'&&c.videoAvailable===false)return toast('视频暂不可用');
    if(this.videoOpening)return;
    if(!['UPLOAD','VOD'].includes(c.sourceType)&&!/^https?:\/\//i.test(c.url||''))return toast('正式课程链接尚未配置');
    const turn=this.videoGeneration=(this.videoGeneration||0)+1;this.videoOpening=true;this.videoRecoveries=0;this.videoPreferredFormat='';
    playback(c.id).then(function(descriptor){if(turn!==that.videoGeneration)return null;return request('/member/courses/'+c.id+'/view',{method:'POST'}).then(function(r){return {descriptor:descriptor,view:r};});}).then(function(result){
      if(!result||turn!==that.videoGeneration)return;
      const r=result.view,descriptor=result.descriptor;
      const position=Math.max(0,Number(r.position)||0);
      that.lastPosition=position;that.lastReportedPosition=position;that.videoCompleted=false;that.videoDuration=0;
      that.videoFormat=descriptor.format;
      that.setData({videoShow:true,videoUrl:descriptor.url,videoCanDownload:descriptor.canDownload!==false,videoPosition:position,videoHeight:150,videoPlaying:false,videoMuted:false,videoFailed:false,videoControlsVisible:true,videoCurrentText:'0:00',videoDurationText:'0:00',videoSeekValue:0,videoMenu:'',videoRate:1});
      that.scheduleVideoRenewal(descriptor);
    }).catch(function(e){if(turn===that.videoGeneration){if(e.code==='vod_video_unavailable')that.showVideoUnavailable();toast(e);}}).finally(function(){if(turn===that.videoGeneration)that.videoOpening=false;});
  },
  scheduleVideoRenewal:function(descriptor){
    clearTimeout(this.videoRenewTimer);const expires=Date.parse(descriptor.expiresAt);if(this.videoPageHidden||!isFinite(expires))return;
    const that=this;this.videoRenewTimer=setTimeout(function(){if(that.data.videoShow)that.refreshVideoAddress(false);},Math.max(1000,expires-Date.now()-60000));
  },
  refreshVideoAddress:function(recovering){
    const course=this.data.course;
    if(!course.id||course.hasVideo===false||course.sourceType==='NONE'||course.sourceType==='VOD'&&course.videoAvailable===false){this.closeVideo();return Promise.resolve();}
    if(!this.data.videoShow||this.videoRenewing)return this.videoRenewing;
    if(recovering&&(this.videoRecoveries||0)>=1){this.showVideoFailure();return Promise.resolve();}
    if(recovering)this.videoRecoveries=(this.videoRecoveries||0)+1;
    const that=this,turn=this.videoGeneration,resume={position:this.lastPosition||0,playing:this.data.videoPlaying,rate:this.data.videoRate};
    const pending=playback(this.data.id,'play',this.videoPreferredFormat).then(function(descriptor){
      if(turn!==that.videoGeneration||!that.data.videoShow)return;
      that.videoFormat=descriptor.format;that.setData({videoCanDownload:descriptor.canDownload!==false});
      if(descriptor.url!==that.data.videoUrl||recovering){that.videoResume=resume;that.setData({videoUrl:'',videoPosition:resume.position,videoFailed:false},function(){if(turn===that.videoGeneration)that.setData({videoUrl:descriptor.url});});}
      that.scheduleVideoRenewal(descriptor);
    }).catch(function(e){if(turn===that.videoGeneration){if(e.code==='vod_video_unavailable')that.showVideoUnavailable();else that.showVideoFailure();toast(e);}}).finally(function(){if(that.videoRenewing===pending)that.videoRenewing=null;});
    this.videoRenewing=pending;return pending;
  },
  videoMetadata:function(e){
    const detail=e.detail||{},duration=Number(detail.duration)||0,position=this.data.videoPosition;
    this.videoDuration=duration;const displayPosition=position>0&&position<duration-2?position:0;this.setData({videoFailed:false,videoCurrentText:videoTime(displayPosition),videoDurationText:videoTime(duration),videoSeekValue:duration?Math.min(1000,Math.max(0,displayPosition/duration*1000)):0});
    if(Number(detail.width)>0&&Number(detail.height)>0){
      const width=wx.getSystemInfoSync().windowWidth,sheetWidth=Math.min(480,width),padding=width<=360?24:32;
      this.setData({videoHeight:(sheetWidth-padding)*Number(detail.height)/Number(detail.width)});
    }
    if(this.videoResume){const resume=this.videoResume;this.videoResume=null;const video=wx.createVideoContext('course-video',this);video.seek(resume.position);video.playbackRate(resume.rate);if(resume.playing)video.play();else video.pause();}
    else if(position>0&&position<duration-2)toast('已回到上次播放位置');
    else if(position>0&&duration>0){this.lastPosition=0;this.lastReportedPosition=0;wx.createVideoContext('course-video',this).seek(0);}
  },
  closeVideo:function(){clearTimeout(this.videoControlsTimer);clearTimeout(this.videoRenewTimer);this.videoGeneration=(this.videoGeneration||0)+1;this.videoOpening=false;this.videoRenewing=null;this.videoResume=null;if(this.data.videoShow&&!this.videoCompleted)this.reportVideo(false);this.setData({videoShow:false,videoMenu:'',videoUrl:''});},
  videoProgress:function(e){
    const position=Number(e.detail.currentTime);if(!isFinite(position))return;
    this.lastPosition=position;this.setData({videoCurrentText:videoTime(position),videoSeekValue:this.videoDuration?Math.min(1000,Math.max(0,position/this.videoDuration*1000)):0});
    if(Math.abs(position-(this.lastReportedPosition||0))>=10){this.lastReportedPosition=position;this.reportVideo(false);}
  },
  videoPaused:function(){clearTimeout(this.videoControlsTimer);this.setData({videoPlaying:false,videoControlsVisible:true});if(!this.videoCompleted&&this.lastPosition>0)this.reportVideo(false);},
  videoEnded:function(e){this.videoCompleted=true;const duration=Number(e&&e.detail&&e.detail.duration)||this.videoDuration;if(duration>0)this.lastPosition=duration;this.setData({videoPlaying:false,videoControlsVisible:true,videoCurrentText:videoTime(this.lastPosition),videoSeekValue:1000});clearTimeout(this.videoControlsTimer);this.reportVideo(true);},
  videoStarted:function(){
    const that=this;clearTimeout(this.videoControlsTimer);this.setData({videoPlaying:true,videoControlsVisible:true,videoMenu:''});
    this.videoControlsTimer=setTimeout(function(){if(that.data.videoShow&&that.data.videoPlaying)that.setData({videoControlsVisible:false});},3000);
  },
  videoError:function(){if(this.data.videoShow){if(this.data.course.sourceType==='VOD'&&this.videoFormat==='m3u8')this.videoPreferredFormat='mp4';this.refreshVideoAddress(true);}},
  showVideoFailure:function(){clearTimeout(this.videoControlsTimer);clearTimeout(this.videoRenewTimer);this.setData({videoFailed:true,videoPlaying:false,videoControlsVisible:true,videoCurrentText:videoTime(this.videoDuration?this.lastPosition:0),videoDurationText:videoTime(this.videoDuration),videoSeekValue:0,videoMenu:''});},
  showVideoUnavailable:function(){this.closeVideo();this.setData({course:Object.assign({},this.data.course,{videoAvailable:false})});},
  toggleVideoControls:function(){this.setData({videoControlsVisible:!this.data.videoControlsVisible,videoMenu:''});},
  toggleVideoPlay:function(){
    const video=wx.createVideoContext('course-video',this);
    if(this.data.videoPlaying)video.pause();else{if(this.videoCompleted){this.videoCompleted=false;this.lastPosition=0;this.lastReportedPosition=0;video.seek(0);}video.play();}
  },
  seekVideo:function(e){const value=Math.max(0,Math.min(1000,Number(e.detail.value)||0)),position=value/1000*(this.videoDuration||0);this.setData({videoSeekValue:value,videoCurrentText:videoTime(position)});wx.createVideoContext('course-video',this).seek(position);},
  muteVideo:function(){this.setData({videoMuted:!this.data.videoMuted});},
  fullscreenVideo:function(){this.setData({videoMenu:''});wx.createVideoContext('course-video',this).requestFullScreen({direction:0});},
  videoMore:function(){this.setData({videoControlsVisible:true,videoMenu:this.data.videoMenu?'':'main'});},
  videoRateMenu:function(){this.setData({videoMenu:'rates',videoRateScroll:Math.max(0,(this.data.videoRates.indexOf(this.data.videoRate)-2)*48)});},
  selectVideoRate:function(e){const value=Number(e.currentTarget.dataset.rate);if(this.data.videoRates.indexOf(value)<0)return;if([0.5,1,1.25,1.5,2].indexOf(value)<0)return toast('当前微信平台不支持该播放速度');wx.createVideoContext('course-video',this).playbackRate(value);this.setData({videoRate:value,videoMenu:''});},
  pictureInPictureVideo:function(){this.setData({videoMenu:''});toast('微信小程序暂不支持手动开启画中画');},
  downloadVideo:function(){
    if(!this.data.course.id||this.data.course.hasVideo===false||this.data.course.sourceType==='NONE')return toast('课程视频待补充');
    if(this.data.videoCanDownload===false)return toast('该课程未开放视频下载');
    const that=this;if(this.videoDownloading||this.data.course.videoAvailable===false)return;this.videoDownloading=true;this.setData({videoMenu:''});playback(this.data.id,'download').then(function(descriptor){wx.downloadFile({url:descriptor.url,success:function(r){if(r.statusCode!==200)return toast('视频下载失败');wx.saveVideoToPhotosAlbum({filePath:r.tempFilePath,success:function(){toast('视频已保存');},fail:toast});},fail:toast,complete:function(){that.videoDownloading=false;}});}).catch(function(e){that.videoDownloading=false;if(e.code==='vod_video_unavailable')that.showVideoUnavailable();toast(e);});
  },
  reportVideo:function(completed){
    if(!this.data.id)return Promise.resolve();
    return request('/member/courses/'+this.data.id+'/progress',{method:'POST',data:{position:Math.round(this.lastPosition||0),completed:!!completed}}).catch(function(){});
  },
  onHide:function(){this.videoPageHidden=true;this.videoShowTurn=(this.videoShowTurn||0)+1;this.videoGeneration=(this.videoGeneration||0)+1;this.videoOpening=false;this.videoRenewing=null;clearTimeout(this.videoControlsTimer);clearTimeout(this.videoRenewTimer);if(this.data.videoShow){wx.createVideoContext('course-video',this).pause();if(!this.videoCompleted)this.reportVideo(false);}},
  onUnload:function(){this.videoPageHidden=true;this.videoShowTurn=(this.videoShowTurn||0)+1;this.closeVideo();},
  toggleDone:function(){const that=this;request('/member/courses/mark',{method:'POST',data:{courseId:this.data.id,completed:!this.data.done}}).then(function(r){that.showReward(r);that.refresh();}).catch(toast);},
  openAttachment:function(e){if(this.attachmentBusy)return;const file=(this.data.course.attachments||[]).find(f=>String(f.id)===String(e.currentTarget.dataset.id));this.attachmentBusy=true;return require('../../services/course-attachments').open(this.data.id,file,false).catch(toast).finally(()=>{this.attachmentBusy=false;});},
  submitAssignment:function(){this.setData({uiPanel:'assignment',uiCourseId:this.data.id});},
  uiDone:function(e){const r=e.detail||{};this.setData({uiPanel:'',workFilter:'我的作业'});this.showReward(r);return this.refresh({afterSubmission:!!r.celebrate});},
  noop:function(){}
});
