import assert from 'node:assert/strict';
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE || 'playwright');
const base=process.env.DRAFT_API_BASE || 'http://localhost:8098/api/v1';
const uiBase=process.env.DRAFT_UI_BASE || 'http://localhost:5175';
let token,project,browser;
async function api(path,method='GET',body) {
 const response=await fetch(base+path,{method,headers:{'Content-Type':'application/json',...(token?{Authorization:`Bearer ${token}`}:{})},body:body?JSON.stringify(body):undefined});
 const data=response.status===204?null:await response.json();
 if(!response.ok)throw Error(`${method} ${path}: ${response.status} ${data?.errorCode??''} ${data?.message??''}`);
 return data;
}
try {
 const email=`draft-acceptance-${crypto.randomUUID()}@example.test`, password=`Accept@${crypto.randomUUID()}7`;
 await api('/auth/register','POST',{email,password,firstName:'Draft',lastName:'Acceptance',locale:'en'});
 const login=await api('/auth/login','POST',{email,password});token=login.accessToken;assert.ok(token);
 const workspace=await api('/workspaces/personal/ensure','POST');
 project=await api(`/workspaces/${workspace.id}/projects`,'POST',{title:'Section assistant acceptance',workspaceType:'ACADEMIC_PROJECT',projectType:'ENGINEERING_PROJECT',documentType:'PROJECT_PROPOSAL',projectBrief:{proposedSolution:'A proposed coordination process',coreFeatures:['Intake','Review','Approval']}});
 const report=await api(`/projects/${project.id}/reports/ensure`,'POST');
 const chapter=await api(`/reports/${report.id}/chapters`,'POST',{type:'INTRODUCTION',title:'Assistant acceptance sections',chapterNumber:9,displayOrder:99});
 const sections=[];
 for(const [type,heading] of [['BACKGROUND','Background'],['PROBLEM_STATEMENT','Problem Statement'],['LITERATURE_REVIEW','Literature Review'],['SYSTEM_REQUIREMENTS','Functional Requirements'],['SYSTEM_REQUIREMENTS','Non-Functional Requirements']]) {
  const section=await api(`/report-chapters/${chapter.id}/sections`,'POST',{type,heading,displayOrder:sections.length+1,aiEnabled:true});sections.push(section);
  const cap=await api(`/report-sections/${section.id}/generation-capabilities`);
  assert.ok(cap.guidance.helperText && !cap.guidance.helperText.includes('Section Drafting'));
  assert.ok(cap.supportedCommands.some(c=>c.command==='/diagram' && c.executionSupported));
 }
 browser=await chromium.launch({headless:true});const context=await browser.newContext({viewport:{width:1280,height:900}});
 await context.addInitScript(({login,workspace})=>{sessionStorage.setItem('raa.accessToken',login.accessToken);sessionStorage.setItem('raa.refreshToken',login.refreshToken);sessionStorage.setItem('raa.user',JSON.stringify(login.user));sessionStorage.setItem('raa.workspaceId',workspace.id);}, {login,workspace});
 const page=await context.newPage();page.on('pageerror',error=>console.log('BROWSER ERROR',error.message));await page.goto(`${uiBase}/app/projects/${project.id}/report`);
 await page.getByText(/Assistant acceptance sections/i).first().click();
 for(const section of sections) {
  await page.locator(`button[title="${section.heading}"]`).last().click();
  await page.getByRole('button',{name:'AI Draft',exact:true}).click();
  const dialog=page.getByRole('dialog',{name:'AI Section Draft Assistant'});await dialog.waitFor();
  const input=dialog.getByRole('textbox',{name:'Temporary generation instructions'});
  const cap=await api(`/report-sections/${section.id}/generation-capabilities`);
  await page.waitForFunction(helper=>document.querySelector('textarea[aria-label="Temporary generation instructions"]')?.placeholder.startsWith(helper),cap.guidance.helperText);
  assert.equal(await input.inputValue(),'');
  console.log(`LIVE helper passed: ${section.heading}`);
  if(section.type==='BACKGROUND') {
   await dialog.getByRole('button',{name:'/diagram',exact:true}).click();assert.equal(await input.inputValue(),'/diagram');
   const responsePromise=page.waitForResponse(r=>r.url().endsWith(`/report-sections/${section.id}/generate`) && r.request().method()==='POST');
   await dialog.getByRole('button',{name:'Generate Preview',exact:true}).click();
   const response=await responsePromise;const result=await response.json();assert.notEqual(result.errorCode,'UNKNOWN_GENERATION_COMMAND');
   assert.ok(!JSON.stringify(result).includes('UNKNOWN_GENERATION_COMMAND'));
   console.log(`LIVE diagram request: HTTP ${response.status()}, ${result.errorCode??'preview returned'}`);
   if(response.ok()) {
    const diagram=result.artifacts?.find(a=>a.type==='DIAGRAM');assert.equal(diagram?.status,'READY');
    assert.ok(result.draftContentJson?.includes('data:image/png;base64,'));
    console.log('LIVE diagram artifact READY: PNG figure returned by the real backend');
   } else assert.equal(await input.inputValue(),'/diagram');
  }
  await dialog.getByRole('button',{name:'Close',exact:true}).click();
 }
 await page.locator('button[title="Background"]').last().click();await page.getByRole('button',{name:'AI Draft',exact:true}).click();
 const dialog=page.getByRole('dialog',{name:'AI Section Draft Assistant'});await dialog.getByRole('button',{name:'/diagram',exact:true}).waitFor();
 for(const width of [1280,768,390,320]) {
  await page.setViewportSize({width,height:900});
  for(const name of ['More commands','Suggestions']) {
   const before=await dialog.boundingBox();await dialog.getByRole('button',{name,exact:true}).click();
   const menu=page.getByRole('menu',{name,exact:true});await menu.waitFor();
   const bounds=await menu.boundingBox(), after=await dialog.boundingBox();assert.ok(bounds.x>=0 && bounds.x+bounds.width<=width+1);assert.ok(bounds.y>=0 && bounds.y+bounds.height<=901);assert.ok(Math.abs(before.height-after.height)<2);
   const css=await menu.evaluate(el=>({overflow:getComputedStyle(el).overflowY,overscroll:getComputedStyle(el).overscrollBehaviorY}));assert.equal(css.overflow,'auto');assert.equal(css.overscroll,'contain');
   await page.keyboard.press('Escape');await menu.waitFor({state:'hidden'});assert.ok(await dialog.isVisible());
  }
  const dimensions=await dialog.evaluate(el=>({width:el.clientWidth,scroll:el.scrollWidth}));assert.ok(dimensions.scroll<=dimensions.width+1);
  await dialog.getByRole('button',{name:'Generate Preview',exact:true}).scrollIntoViewIfNeeded();assert.ok(await dialog.getByRole('button',{name:'Generate Preview',exact:true}).isVisible());
  await page.screenshot({path:`draft-assistant-live-${width}.png`,fullPage:true});
  console.log(`LIVE layout passed: ${width}px, independent menu scroll, viewport containment, unchanged modal height`);
 }
 await page.setViewportSize({width:1280,height:900});
 await page.evaluate(()=>{document.documentElement.dataset.theme='dark';});
 await dialog.getByRole('button',{name:'More commands',exact:true}).click();
 const darkMenu=page.getByRole('menu',{name:'More commands',exact:true});await darkMenu.waitFor();
 assert.equal(await darkMenu.evaluate(el=>getComputedStyle(el).backgroundColor),await dialog.evaluate(el=>getComputedStyle(el).backgroundColor));
 await page.screenshot({path:'draft-assistant-live-dark-menu.png',fullPage:true});await page.keyboard.press('Escape');
 console.log('LIVE dark theme menu matches modal surface');
 await dialog.getByRole('button',{name:'Suggestions',exact:true}).click();await page.getByRole('menuitem').first().click();assert.ok(await dialog.getByRole('textbox',{name:'Temporary generation instructions'}).inputValue());
 console.log('LIVE suggestion insertion passed');
} catch(error) {
 if(browser) { const page=browser.contexts()[0]?.pages()[0];if(page){await page.screenshot({path:'draft-assistant-browser-failure.png',fullPage:true});console.log('BROWSER URL',page.url());console.log('BROWSER TEXT',(await page.locator('body').innerText()).slice(0,5000));} }
 throw error;
} finally {
 if(browser)await browser.close();
 if(project&&token){await api(`/projects/${project.id}/trash`,'POST');await api(`/projects/${project.id}/permanent`,'DELETE',{confirmation:'DELETE'});console.log('Disposable acceptance project purged');}
}
