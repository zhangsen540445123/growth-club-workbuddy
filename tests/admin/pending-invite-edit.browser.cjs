const assert=require('node:assert/strict'),path=require('node:path'),fs=require('node:fs/promises');
const {chromium}=require(process.env.PLAYWRIGHT_MODULE||'playwright');
const base='http://127.0.0.1:'+(process.env.ADMIN_TEST_PORT||5180)+'/admin/';
const out=path.resolve(process.env.TEMP||require('node:os').tmpdir(),'gcw-pending-invite-verification');
const state={role:'admin',meta:{currentYear:2027,currentMonth:1},courses:[],posts:[],members:[],invites:[{id:7,memberNo:'GCW-2027-0007',displayName:'待认领测试',role:'member',memberYear:2027,status:'pending',contact:'13900009501'},{id:8,memberNo:'GCW-2027-0008',displayName:'另一位测试',role:'assistant',memberYear:2027,status:'pending',contact:'13900009502'}],config:{},enums:{yearList:[{year:2027,status:'active'}]}};
async function run(){
  const browser=await chromium.launch({headless:true,channel:'chrome'}),context=await browser.newContext({viewport:{width:1440,height:1000}});
  const errors=[],saves=[],requests=[];let failNext='',release,reachedSave;
  await context.addInitScript(()=>{localStorage.setItem('gcw_admin_token','pending-edit-fixture');localStorage.setItem('gcw_admin_user',JSON.stringify({displayName:'测试管理员'}));});
  await context.route('**/api/**',async route=>{
    const request=route.request(),url=new URL(request.url());requests.push(url.pathname);let data={};
    if(url.pathname==='/api/admin/state')data=state;
    else if(url.pathname==='/api/admin/invites/7'&&request.method()==='POST'){
      const body=request.postDataJSON();saves.push(body);
      if(release===null)await new Promise(resolve=>{release=resolve;reachedSave();});
      if(failNext){const message=failNext;failNext='';await route.fulfill({status:400,contentType:'application/json',body:JSON.stringify({code:400,message,errorCode:'fixture_rejection'})});return;}
      Object.assign(state.invites[0],{displayName:body.display_name,contact:body.contact});data={ok:true};
    }else if(url.pathname==='/api/appearance/active'){await route.fulfill({status:503,contentType:'application/json',body:'{}'});return;}
    await route.fulfill({contentType:'application/json',body:JSON.stringify({code:200,data})});
  });
  const page=await context.newPage();page.on('pageerror',error=>errors.push(error.message));
  await fs.mkdir(out,{recursive:true});
  try{
    await page.goto(base+'#/members');
    let row=page.getByRole('row').filter({hasText:'GCW-2027-0007'});
    await row.getByRole('button',{name:'编辑',exact:true}).click();
    await page.getByLabel('姓名 / 昵称',{exact:true}).fill('更正姓名');
    await page.getByLabel('手机号',{exact:true}).fill('123');await page.getByRole('button',{name:'保存修改',exact:true}).click();
    await page.getByRole('alert').getByText('请填写有效的 11 位手机号。').waitFor();assert.equal(saves.length,0);
    failNext='该手机号已登记，一个手机号只能对应一个身份。';
    await page.getByLabel('手机号',{exact:true}).fill('13900009502');await page.getByRole('button',{name:'保存修改',exact:true}).click();
    await page.getByRole('alert').getByText('该手机号已登记，一个手机号只能对应一个身份。').waitFor();
    assert.equal(await page.getByLabel('姓名 / 昵称',{exact:true}).inputValue(),'更正姓名');
    const claimedMessage='该用户已认领或名单状态已变化，请刷新后在会员名册中处理。';failNext=claimedMessage;
    await page.getByLabel('手机号',{exact:true}).fill('13900009503');await page.getByRole('button',{name:'保存修改',exact:true}).click();
    await page.getByRole('alert').getByText(claimedMessage).waitFor();
    await page.getByRole('button',{name:'关闭',exact:true}).click();assert.equal(saves.length,2);
    await row.getByRole('button',{name:'编辑',exact:true}).click();
    assert.equal(await page.getByLabel('手机号',{exact:true}).inputValue(),'13900009501');
    await page.getByLabel('姓名 / 昵称',{exact:true}).fill('更正姓名');await page.getByLabel('手机号',{exact:true}).fill('+86 139-0000-9503');
    await page.screenshot({path:path.join(out,'desktop.png'),fullPage:true});
    await page.setViewportSize({width:390,height:844});
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'Mobile must not overflow');
    await page.screenshot({path:path.join(out,'mobile.png'),fullPage:true});
    release=null;const pendingSave=new Promise(resolve=>reachedSave=resolve);await page.getByRole('button',{name:'保存修改',exact:true}).click();await pendingSave;
    await page.waitForFunction(()=>document.querySelector('#pending-contact')?.disabled===true);
    assert.equal(await page.getByRole('button',{name:'关闭',exact:true}).isDisabled(),true);
    assert.equal(saves.length,3);release();await page.locator('.drawer-mask').waitFor({state:'detached'});
    await row.getByText('13900009503',{exact:true}).waitFor();assert.match(await row.innerText(),/更正姓名/);assert.match(await row.innerText(),/GCW-2027-0007/);
    assert.deepEqual(saves[2],{display_name:'更正姓名',contact:'13900009503'});assert.deepEqual(errors,[]);
    assert.equal(requests.filter(value=>value==='/api/admin/invites').length,0);
    console.log(JSON.stringify({passed:true,editAttempts:saves.length,screenshots:out},null,2));
  }catch(error){await page.screenshot({path:path.join(out,'failure.png'),fullPage:true});throw error;}
  finally{await browser.close();}
}
run().catch(error=>{console.error(error);process.exitCode=1;});
