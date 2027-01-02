const assert=require('node:assert/strict'),path=require('node:path'),fs=require('node:fs/promises');
const {chromium}=require(process.env.PLAYWRIGHT_MODULE||'playwright');
const base='http://127.0.0.1:'+(process.env.ADMIN_TEST_PORT||5180)+'/admin/';
const out=path.resolve(process.env.TEMP||require('node:os').tmpdir(),'gcw-post-editor-verification');
const key='a'.repeat(32),imagePath='/api/files/public/'+key;
const state={role:'admin',meta:{currentYear:2027,currentMonth:1},courses:[],posts:[],members:[],invites:[],config:{},enums:{yearList:[{year:2027,status:'active'}],categories:['全部','强哥思考笔记'],roleLabels:{admin:'管理员'}}};
async function run(){
  const browser=await chromium.launch({headless:true,channel:'chrome'}),context=await browser.newContext({viewport:{width:1440,height:1000}});
  await context.addInitScript(()=>{localStorage.setItem('gcw_admin_token','post-editor-fixture');localStorage.setItem('gcw_admin_user',JSON.stringify({displayName:'测试管理员'}));});
  const errors=[],saves=[],patches=[],imageRequests=[];let posts=[],failNext=false,releaseUpload;
  const uploadGate=new Promise(resolve=>releaseUpload=resolve);
  const page=await context.newPage();page.on('pageerror',e=>errors.push(e.message));
  const png=await page.evaluate(()=>{
    const canvas=document.createElement('canvas');canvas.width=640;canvas.height=260;
    const c=canvas.getContext('2d');c.fillStyle='#edf5ee';c.fillRect(0,0,640,260);c.fillStyle='#2d5e43';c.font='bold 30px sans-serif';c.fillText('FOCUS  /  ACTION  /  REVIEW',40,75);
    ['One small step','Every single day','Keep moving'].forEach((s,i)=>{c.fillStyle=['#2d5e43','#b75b3f','#345989'][i];c.fillRect(40+i*195,115,170,90);c.fillStyle='white';c.font='18px sans-serif';c.fillText(s,50+i*195,168);});return canvas.toDataURL('image/png').split(',')[1];
  });
  const image=Buffer.from(png,'base64');
  await context.route('**/api/**',async route=>{
    const request=route.request(),url=new URL(request.url()),method=request.method();let data={};
    if(url.pathname===imagePath){imageRequests.push({authorization:request.headers().authorization,type:request.resourceType()});await route.fulfill({contentType:'image/png',body:image});return;}
    if(url.pathname==='/api/admin/state')data=state;
    else if(url.pathname==='/api/admin/posts')data={items:posts,total:posts.length,pages:1};
    else if(url.pathname==='/api/files/upload'){
      await uploadGate;data={key,id:8,url:imagePath};
    }else if(url.pathname==='/api/admin/team-posts'&&method==='POST'){
      const input=request.postDataJSON();saves.push(input);
      if(failNext){failNext=false;await route.fulfill({status:500,contentType:'application/json',body:JSON.stringify({code:500,message:'模拟保存失败，请重试'})});return;}
      posts=[{...input,id:9,kind:'official',name:'邹小强',tag:'强哥思考笔记',visibility:'public',likes:0,replies:[]}];data={ok:true,id:9};
    }else if(url.pathname==='/api/admin/posts/9'&&method==='POST'){
      const input=request.postDataJSON().patch;patches.push(input);Object.assign(posts[0],input);data={ok:true};
    }else if(url.pathname==='/api/appearance/active'){await route.fulfill({status:503,contentType:'application/json',body:'{}'});return;}
    await route.fulfill({contentType:'application/json',body:JSON.stringify({code:200,data})});
  });
  await fs.mkdir(out,{recursive:true});
  try{
    await page.goto(base+'#/community');await page.getByRole('button',{name:'发布团队动态',exact:true}).click();
    await page.locator('#team-title').fill('强哥思考笔记：把今天过好');
    const editor=page.locator('.post-editor .ql-editor');await editor.waitFor();await editor.click();
    await editor.evaluate(el=>{
      const clipboardData=new DataTransfer();clipboardData.setData('text/html','<h1>从一件小事开始</h1><p>把注意力放在可以改变的事情上。</p><ul><li>每天留出十分钟复盘</li><li><strong>先行动，再优化</strong></li></ul><p>今天的一小步</p>');
      el.dispatchEvent(new ClipboardEvent('paste',{bubbles:true,cancelable:true,clipboardData}));
    });
    await editor.locator('h1').waitFor();assert.equal(await editor.locator('li[data-list="bullet"]').count(),2);assert.equal(await editor.locator('strong').count(),1);
    await editor.press('Control+End');await editor.press('Home');await page.getByRole('combobox',{name:'段落格式'}).selectOption('2');assert.equal(await editor.locator('h2').count(),1);
    await editor.press('Control+End');await editor.press('Control+Shift+ArrowLeft');await page.getByRole('button',{name:'加粗',exact:true}).click();assert.ok(await editor.locator('strong').count()>=2);
    await editor.press('Control+End');
    const chooser=page.waitForEvent('filechooser');await page.getByRole('button',{name:'插入图片',exact:true}).click();await (await chooser).setFiles({name:'每日思考.png',mimeType:'image/png',buffer:image});
    await page.getByText('正在上传配图…',{exact:true}).waitFor();assert.equal(await page.getByRole('button',{name:'发布',exact:true}).isDisabled(),true);releaseUpload();
    await page.waitForFunction(()=>{const image=document.querySelector('.ql-editor img');return image?.complete&&image.naturalWidth>0;});
    assert.equal(await page.getByRole('button',{name:'发布',exact:true}).isEnabled(),true);
    await page.screenshot({path:path.join(out,'desktop.png'),fullPage:true});
    failNext=true;await page.getByRole('button',{name:'发布',exact:true}).click();await page.getByRole('alert').getByText('模拟保存失败，请重试').waitFor();assert.match(await editor.innerText(),/从一件小事开始/);
    await page.getByRole('button',{name:'发布',exact:true}).click();await page.locator('.drawer-mask').waitFor({state:'detached'});
    assert.match(saves[1].bodyHtml,/<h1>/);assert.match(saves[1].bodyHtml,/<ul>/);assert.match(saves[1].bodyHtml,/<strong>/);assert.match(saves[1].bodyHtml,new RegExp(imagePath));assert.doesNotMatch(saves[1].bodyHtml,/blob:|data-source|ql-/);assert.match(saves[1].body,/每天留出十分钟复盘/);
    await page.waitForFunction(()=>document.querySelector('.post-rich-body img')?.naturalWidth>0);
    await page.getByRole('button',{name:'编辑动态',exact:true}).click();await editor.locator('h1').waitFor();assert.equal(await editor.locator('img').count(),1);
    await page.setViewportSize({width:390,height:844});await editor.scrollIntoViewIfNeeded();
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'Mobile must not overflow');
    await page.screenshot({path:path.join(out,'mobile.png'),fullPage:true});await page.getByRole('button',{name:'保存',exact:true}).click();await page.locator('.drawer-mask').waitFor({state:'detached'});assert.match(patches[0].bodyHtml,/<ul>/);assert.match(patches[0].bodyHtml,new RegExp(imagePath));
    await page.getByRole('button',{name:'发布团队动态',exact:true}).click();assert.equal(await page.locator('#team-title').inputValue(),'');assert.equal((await editor.innerText()).trim(),'');
    assert.ok(imageRequests.length>=2);assert.equal(imageRequests.every(value=>value.authorization==='Bearer post-editor-fixture'),true,JSON.stringify(imageRequests));assert.deepEqual(errors,[]);
    console.log(JSON.stringify({passed:true,publishAttempts:saves.length,edits:patches.length,authenticatedImages:imageRequests.length,screenshots:out},null,2));
  }catch(error){console.error(await page.locator('.post-editor').innerHTML().catch(()=>''));console.error(errors);await page.screenshot({path:path.join(out,'failure.png'),fullPage:true});throw error;}
  finally{await browser.close();}
}
run().catch(error=>{console.error(error);process.exitCode=1;});
