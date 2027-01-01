const assert=require('node:assert/strict');
const path=require('node:path');
const fs=require('node:fs/promises');
const {chromium}=require(process.env.PLAYWRIGHT_MODULE||'playwright');
const port=process.env.ADMIN_TEST_PORT||5173;
const base=`http://127.0.0.1:${port}/admin/`;
const out=path.resolve(process.env.TEMP||require('node:os').tmpdir(),'gcw-course-editor-verification');
const course={id:4,title:'年度计划训练营',year:2027,month:1,published:true,publicAccess:false,sourceType:'NONE',assignment:'第一段作业要求\n\n第二段需要保留换行',attachments:[]};
const state={role:'admin',meta:{currentYear:2027,currentMonth:1},courses:[course],posts:[],members:[],invites:[],config:{},enums:{yearList:[{year:2027,status:'active'},{year:2026,status:'archived'}],roleLabels:{admin:'管理员'}}};
state.members=[{userId:'assistant-fixture',memberNo:'STAFF',displayName:'跨年度助教',role:'assistant',memberYear:2020,status:'active'},{userId:'member-fixture',memberNo:'MEMBER',displayName:'本年会员',role:'member',memberYear:2027,status:'active'}];
async function run(){
  const browser=await chromium.launch({headless:true,channel:'chrome'});
  const context=await browser.newContext({viewport:{width:1440,height:1000}});
  await context.addInitScript(()=>{localStorage.setItem('gcw_admin_token','local-browser-fixture');localStorage.setItem('gcw_admin_user',JSON.stringify({displayName:'测试管理员'}));});
  const saves=[],errors=[];let attachmentRequest=false;
  await context.route('**/api/**',async route=>{
    const url=new URL(route.request().url()),method=route.request().method();let data={};
    if(url.pathname==='/api/admin/state')data=state;
    else if(['/api/admin/media/assets','/api/admin/media/uploads'].includes(url.pathname))data=[];
    else if(url.pathname==='/api/admin/vod/assets')data={items:[],total:0};
    else if(url.pathname==='/api/admin/courses'&&method==='POST'){const saved=route.request().postDataJSON();saves.push(saved);Object.assign(course,saved);data={ok:true,id:4};}
    else if(url.pathname==='/api/admin/course-attachments'){attachmentRequest=true;data={id:8,name:'作业模板.pdf',contentType:'application/pdf',size:10};}
    else if(url.pathname==='/api/admin/members/import')data={created:0,items:[],skipped:[{row:1,display_name:'重复会员',contact:'13800138000',reason:'手机号已登记，跳过避免重复'}]};
    else if(url.pathname==='/api/appearance/active'){await route.fulfill({status:503,contentType:'application/json',body:'{}'});return;}
    await route.fulfill({contentType:'application/json',body:JSON.stringify({code:200,data})});
  });
  const page=await context.newPage();page.on('pageerror',e=>errors.push(e.message));
  await fs.mkdir(out,{recursive:true});
  try{
    await page.goto(base+'#/courses');await page.getByRole('button',{name:'编辑',exact:true}).click();
    const editor=page.locator('.ql-editor');await editor.waitFor();assert.match(await editor.innerText(),/第一段作业要求/);
    await editor.fill('第一段作业要求\n\n重点作业');await editor.press('Control+End');await editor.press('Control+Shift+ArrowLeft');
    await page.getByRole('button',{name:'加粗',exact:true}).click();assert.ok(await editor.locator('strong').count()>0,'Bold selection should be represented in the editor');
    await page.getByRole('checkbox').check();
    await page.locator('.attachment-upload input').setInputFiles({name:'作业模板.pdf',mimeType:'application/pdf',buffer:Buffer.from('%PDF-1.7')});
    await page.locator('.attachment-row').getByText('作业模板.pdf').waitFor();assert.equal(attachmentRequest,true);
    await page.screenshot({path:path.join(out,'desktop.png'),fullPage:true});
    await page.getByRole('button',{name:'保存并发布',exact:true}).click();await page.locator('.drawer-mask').waitFor({state:'detached'});
    assert.equal(saves.length,1);assert.equal(saves[0].publicAccess,true);assert.equal(saves[0].attachments[0].id,8);assert.match(saves[0].assignmentHtml,/<strong>/);
    await page.setViewportSize({width:390,height:844});await page.getByRole('button',{name:'编辑',exact:true}).click();await editor.waitFor();
    assert.equal(await page.getByRole('checkbox').isChecked(),true);assert.match(await editor.innerHTML(),/<strong>/);await page.locator('.attachment-row').getByText('作业模板.pdf').waitFor();
    const dimensions=await page.evaluate(()=>({viewport:innerWidth,doc:document.documentElement.scrollWidth,drawer:document.querySelector('.drawer').getBoundingClientRect().toJSON()}));
    assert.ok(dimensions.doc<=dimensions.viewport+1,'Mobile page must not overflow horizontally');assert.ok(dimensions.drawer.width<=dimensions.viewport+1);
    await page.screenshot({path:path.join(out,'mobile.png'),fullPage:true});
    await page.getByRole('button',{name:'保存并发布',exact:true}).scrollIntoViewIfNeeded();
    await page.screenshot({path:path.join(out,'mobile-actions.png'),fullPage:true});
    assert.equal(await page.getByText('taskList.find is not a function',{exact:true}).count(),0);
    await page.getByRole('button',{name:'关闭',exact:true}).click();
    course.assignmentHtml='<h2>Existing heading</h2><blockquote>Existing quote</blockquote><p><s>Existing strike</s></p>';
    await page.reload();await page.getByRole('button',{name:'编辑',exact:true}).click();await editor.waitFor();
    assert.equal(await editor.locator('h2').count(),1);assert.equal(await editor.locator('blockquote').count(),1);assert.equal(await editor.locator('s').count(),1);
    await editor.press('Control+End');await editor.press('End');await editor.press('x');
    await page.getByRole('button',{name:'保存并发布',exact:true}).click();await page.locator('.drawer-mask').waitFor({state:'detached'});
    assert.match(saves.at(-1).assignmentHtml,/<h2>/);assert.match(saves.at(-1).assignmentHtml,/<blockquote>/);assert.match(saves.at(-1).assignmentHtml,/<s>/);
    await page.getByRole('button',{name:'编辑',exact:true}).click();await editor.waitFor();assert.equal(await editor.locator('h2').count(),1);assert.equal(await editor.locator('blockquote').count(),1);assert.equal(await editor.locator('s').count(),1);await page.getByRole('button',{name:'关闭',exact:true}).click();
    await page.setViewportSize({width:1440,height:1000});await page.goto(base+'#/members');
    await page.locator('#nav select').selectOption('2026');
    await page.getByRole('row').filter({hasText:'跨年度助教'}).waitFor();assert.equal(await page.getByRole('row').filter({hasText:'本年会员'}).count(),0);
    await page.getByRole('button',{name:'批量导入会员',exact:true}).click();
    await page.locator('.drawer textarea').fill('重复会员,13800138000');
    page.once('dialog',dialog=>dialog.accept());await page.getByRole('button',{name:'解析并导入',exact:true}).click();
    await page.getByText(/第 1 条 · 重复会员 · 13800138000/).waitFor();
    await page.getByRole('button',{name:'关闭',exact:true}).click();await page.getByRole('button',{name:'批量导入会员',exact:true}).click();
    assert.equal(await page.locator('.drawer textarea').inputValue(),'');
    assert.deepEqual(errors,[]);console.log(JSON.stringify({passed:true,saves:saves.length,attachmentsUploaded:attachmentRequest,screenshots:out},null,2));
  }finally{await browser.close();}
}
run().catch(e=>{console.error(e);process.exitCode=1;});
