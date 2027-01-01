function asArray(value) { return Array.isArray(value)?value:[]; }
function published(state, year) {
  const cfg=(state||{}).config||{};
  return asArray(cfg.courses).filter(function(c){return c.published!==false&&c.published!==0&&(!c.year||Number(c.year)===Number(year));}).map(function(c){const templates=asArray((cfg.templatesByCourse||{})[c.id]),stat=asArray(((state||{}).courseStats||{}).courses).find(function(s){return String(s.id)===String(c.id);})||{};const x=Object.assign({},c,stat),counts=assignmentCounts(state,c.id);x.doneTasks=counts['我的作业'];x.note=counts['伙伴作业']+' 份打卡 · '+(x.doneTasks>0?'我已提交 '+x.doneTasks+' 份':'我未提交')+(stat.videoCompleted||stat.learned?' · 已学':'');if(templates.length)x.assignment=(c.assignment?c.assignment+'\n':'')+templates.map(function(t){return (t.title||'')+(t.prompt?'：'+t.prompt:'');}).join('\n');return x;});
}
function assignmentCounts(state,id){
  const st=state||{},stat=asArray((st.courseStats||{}).courses).find(function(c){return String(c.id)===String(id);})||{},counts={};
  [['伙伴作业','assignmentCount'],['精选作业','featuredAssignmentCount'],['我的作业','doneTasks']].forEach(function(pair){
    const value=stat[pair[1]];
    counts[pair[0]]=value!==undefined&&value!==null&&Number.isFinite(Number(value))?Math.max(0,Number(value)):works(st.posts,id,pair[0]).length;
  });
  return counts;
}
function summary(state) {
  const st=state||{},cfg=st.config||{},meta=st.meta||{},profile=st.profile||{};
  const year=Number(cfg.currentYear||meta.currentYear||new Date().getFullYear());
  const month=Number(cfg.currentMonth||meta.currentMonth||new Date().getMonth()+1);
  const courses=published(st,year),current=courses.filter(function(c){return Number(c.month)===month;}),done={};
  asArray(st.done).forEach(function(id){done[id]=true;});
  const n=current.filter(function(c){return done[c.id];}).length,likes={},saved={};
  asArray(st.likes).forEach(function(id){likes[id]=true;});asArray(st.saved).forEach(function(id){saved[id]=true;});
  return {state:st,year:year,month:month,score:asArray((st.game||{}).ledger).reduce(function(n,x){return n+(Number(x.points)||0);},0),unread:asArray(st.notifications).some(function(n){return !n.read;}),userId:String(profile.userId||profile.user_id||''),displayName:profile.displayName||profile.display_name||'我',avatarInitial:String(profile.displayName||profile.display_name||'我').slice(-1),allCourses:courses,doneMap:done,likedMap:likes,savedMap:saved,courseCount:current.length,doneCount:n,progressPercent:current.length?n/current.length*100:0,annualTheme:cfg.annualTheme||'定好年目标，过好小日子',monthEyebrow:cfg.monthEyebrow||'学习主题',monthTitles:cfg.months||{},notifications:asArray(st.notifications),notices:asArray(cfg.notices).filter(function(n){return n.published!==false&&n.published!==0;})};
}
function square(posts,filter,query){return asArray(posts).filter(function(p){return !p.private&&!p.hidden&&(filter==='全部'||(filter==='精选'?p.featured:p.tag===filter))&&(!query||[p.title,p.body,p.name,p.tag].join('').indexOf(query)>=0);}).slice().sort(function(a,b){return Number(!!b.pinned)-Number(!!a.pinned);});}
function works(posts,id,filter){return asArray(posts).filter(function(p){return String(p.task)===String(id)&&(!p.kind||p.kind==='assignment')&&!p.hidden&&(filter==='我的作业'?p.name==='我':!p.private&&(filter!=='精选作业'||p.featured));});}
function questions(items,tab,query){return asArray(items).filter(function(q){return (tab==='我的答疑库'?q.name==='我':tab==='伙伴问答'?q.public:q.public||q.name==='我')&&(!query||String(q.body||'').indexOf(query)>=0);}).map(function(q){const answers=q.answers||[];return Object.assign({},q,{statusText:answers.some(function(a){return a.team;})?'已回答 · 官方':q.status||'等待团队答疑'});});}
module.exports={published,summary,square,works,questions,assignmentCounts};
