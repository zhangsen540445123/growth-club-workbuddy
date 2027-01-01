const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const model=require('../../miniprogram/utils/ui-model');

function state(){
  return {
    config:{currentYear:2027,currentMonth:1,courses:[
      {id:7,year:2027,month:1,title:'January',published:true,assignment:'Write your thoughts'},
      {id:8,year:2027,month:2,title:'February',published:true},
      {id:9,year:2026,month:1,title:'Last year',published:true}
    ],templatesByCourse:{7:[]}},
    done:[7],posts:[],courseStats:{total:3,learned:2,tasks:0,doneTasks:5,lastTitle:'February',courses:[
      {id:7,month:1,tasks:0,assignmentCount:12,featuredAssignmentCount:3,doneTasks:1,learned:true},
      {id:8,month:2,tasks:0,assignmentCount:5,featuredAssignmentCount:0,doneTasks:4,videoCompleted:true},
      {id:9,month:1,tasks:0,assignmentCount:9,doneTasks:6,learned:true}
    ]}
  };
}

function page(file,st){
  let definition;
  vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../../miniprogram/pages',file),'utf8'),{
    Page:value=>definition=value,
    require:name=>name.endsWith('/ui-model')?model:{},
    wx:{pageScrollTo(){}}
  });
  return {...definition,data:{...structuredClone(definition.data),...model.summary(st)},setData(values,done){Object.assign(this.data,values);if(done)done();}};
}

test('course count comes from submitted assignments, not the zero template count',()=>{
  const st=state(),course=model.published(st,2027)[0];
  assert.equal(course.note,'12 份打卡 · 我已提交 1 份 · 已学');
  assert.equal(course.doneTasks,1);
  assert.equal(course.assignment,'Write your thoughts');
  assert.deepEqual(model.assignmentCounts(st,'7'),{'伙伴作业':12,'精选作业':3,'我的作业':1});
});

test('unsubmitted course has a real community count and an explicit personal status',()=>{
  const st=state();st.courseStats.courses[0].doneTasks=0;
  assert.equal(model.published(st,2027)[0].note,'12 份打卡 · 我未提交 · 已学');
});

test('older cached states fall back to visible work, without leaking private or hidden work',()=>{
  const st={posts:[
    {id:1,task:7,kind:'assignment',name:'Other',featured:true},
    {id:2,task:7,kind:'assignment',name:'我'},
    {id:3,task:7,kind:'assignment',name:'Other',private:true,featured:true},
    {id:4,task:7,kind:'assignment',name:'我',private:true},
    {id:5,task:7,kind:'assignment',name:'我',hidden:true},
    {id:6,task:7,kind:'post',name:'我'},
    {id:7,task:8,kind:'assignment',name:'我'}
  ]};
  assert.deepEqual(model.assignmentCounts(st,7),{'伙伴作业':2,'精选作业':1,'我的作业':2});
  st.courseStats={courses:[{id:7,assignmentCount:0,featuredAssignmentCount:0,doneTasks:0}]};
  assert.deepEqual(model.assignmentCounts(st,7),{'伙伴作业':0,'精选作业':0,'我的作业':0});
});

test('monthly header and training camp both use the selected month and year',()=>{
  const p=page('courses/courses.js',state());p.updateMonth();
  assert.equal(p.data.courses.length,1);
  assert.equal(p.data.monthDoneTasks,1);
  assert.equal(p.data.monthDone,1);
  assert.equal(p.data.monthProgress,100);
  assert.equal(p.data.courseSummary,'本月 1 项课程 · 已学 1 项 · 我已提交 1 份打卡');
  p.changeMonth({currentTarget:{dataset:{month:2}}});
  assert.equal(p.data.monthDoneTasks,4);
  assert.equal(p.data.monthDone,1);
  assert.equal(p.data.courseSummary,'本月 1 项课程 · 已学 1 项 · 我已提交 4 份打卡 · 上次学到「February」');
  p.changeMonth({currentTarget:{dataset:{month:3}}});
  assert.equal(p.data.monthDoneTasks,0);
  assert.equal(p.data.monthProgress,0);
  assert.equal(p.data.courseSummary,'本月 0 项课程 · 已学 0 项 · 我已提交 0 份打卡');
});

test('submitting without templates refreshes the list, personal total and detail tab counts',()=>{
  const st=state();st.courseStats.courses[0].doneTasks=0;
  const p=page('courses/courses.js',st);p.updateMonth();
  assert.equal(p.data.monthDoneTasks,0);
  st.courseStats.courses[0].doneTasks=1;
  st.courseStats.courses[0].assignmentCount=13;
  st.posts=[{id:42,task:7,kind:'assignment',name:'我'}];
  p.setData(model.summary(st));p.applyState();
  assert.equal(p.data.monthDoneTasks,1);
  assert.equal(p.data.courses[0].note,'13 份打卡 · 我已提交 1 份 · 已学');
  const detail=page('course-detail/course-detail.js',st);detail.data.id=7;
  detail.updatePosts();
  assert.deepEqual(detail.data.workCounts,{'伙伴作业':13,'精选作业':3,'我的作业':1});
  assert.equal(detail.data.visiblePosts.length,1);
  detail.changeWorkFilter({currentTarget:{dataset:{tab:'精选作业'}}});
  assert.equal(detail.data.workCounts['伙伴作业'],13);
  assert.equal(detail.data.visiblePosts.length,0);
  detail.changeWorkFilter({currentTarget:{dataset:{tab:'我的作业'}}});
  assert.equal(detail.data.visiblePosts[0].id,42);
});

test('templates never serve as the assignment-progress denominator in the page markup',()=>{
  const list=fs.readFileSync(path.join(__dirname,'../../miniprogram/pages/courses/courses.wxml'),'utf8');
  const detail=fs.readFileSync(path.join(__dirname,'../../miniprogram/pages/course-detail/course-detail.wxml'),'utf8');
  assert.doesNotMatch(list,/monthTasks/);
  assert.ok(list.includes('我已提交 {{monthDoneTasks}} 份打卡'));
  assert.ok(detail.includes('{{workCounts[item]||0}}'));
});
