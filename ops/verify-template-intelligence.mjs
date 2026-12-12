import assert from 'node:assert/strict';
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE || 'playwright');
const base=process.env.TEMPLATE_API_BASE || 'http://localhost:8098/api/v1';
const uiBase=process.env.TEMPLATE_UI_BASE || 'http://localhost:5174';
let token;
async function api(path,method='GET',body){const r=await fetch(base+path,{method,headers:{'Content-Type':'application/json',...(token?{Authorization:`Bearer ${token}`}:{})},body:body?JSON.stringify(body):undefined});const data=r.status===204?null:await r.json();if(!r.ok)throw Error(`${method} ${path}: ${r.status} ${data?.message}`);return data;}
const email=`template-acceptance-${crypto.randomUUID()}@example.test`,password=`Accept@${crypto.randomUUID()}7`;
await api('/auth/register','POST',{email,password,firstName:'Template',lastName:'Acceptance',locale:'en'});
const login=await api('/auth/login','POST',{email,password}); token=login.accessToken;
const workspace=await api('/workspaces/personal/ensure','POST');
let software;
for(const [workspaceType,projectType,researchType] of [['ACADEMIC_PROJECT','SOFTWARE_SYSTEM_DEVELOPMENT',null],['ACADEMIC_RESEARCH',null,'QUANTITATIVE_SURVEY'],['COURSEWORK',null,null]]) {
 const p=await api(`/workspaces/${workspace.id}/projects`,'POST',{title:`Template acceptance ${workspaceType}`,workspaceType,projectType,researchType});
 const rec=await api(`/projects/${p.id}/template-recommendations`); assert.ok(rec.length);assert.ok(rec[0].supportedWorkspaceType.includes(workspaceType));
 if(projectType==='SOFTWARE_SYSTEM_DEVELOPMENT'){assert.ok(rec[0].templateName.includes('Software'));software=p;}
 if(researchType) assert.ok(!rec[0].templateName.includes('Software'));
 console.log(`PASS ranking ${workspaceType}: ${rec[0].templateName}`);
}
const report=await api(`/projects/${software.id}/reports/ensure`,'POST');
const chapter=await api(`/reports/${report.id}/chapters`,'POST',{type:'CUSTOM',title:'Acceptance retained chapter',displayOrder:99});
const section=await api(`/report-chapters/${chapter.id}/sections`,'POST',{type:'CUSTOM',heading:'Preserve this accepted text',displayOrder:1});
await api(`/report-sections/${section.id}`,'PATCH',{content:'User content retained by template application.',plainText:'User content retained by template application.'});
const rec=await api(`/projects/${software.id}/template-recommendations`);const target=rec[0].templateId;
const impact=await api(`/projects/${software.id}/template-impact-preview`,'POST',{templateId:target});assert.ok(impact.existingContentPreserved.includes(section.heading));
await api(`/projects/${software.id}/template-selection`,'POST',{templateId:target});
const structure=await api(`/reports/${report.id}/structure`);assert.ok(JSON.stringify(structure).includes(section.id));const savedSections=await api(`/report-chapters/${chapter.id}/sections`); assert.ok(JSON.stringify(savedSections).includes('User content retained'));
const workflow=await api(`/projects/${software.id}/workflow-descriptor`);assert.ok(workflow.modules.some(m=>m.label==='Testing'));assert.ok(workflow.sectionRequirements.some(s=>s.heading==='Testing'));
console.log('PASS impact, stable section identity, content preservation, workflow requirements');
const browser=await chromium.launch({headless:true});
try {
 const context=await browser.newContext({viewport:{width:1280,height:900}});
 await context.addInitScript(({login,workspace})=>{sessionStorage.setItem('raa.accessToken',login.accessToken);sessionStorage.setItem('raa.refreshToken',login.refreshToken);sessionStorage.setItem('raa.user',JSON.stringify(login.user));sessionStorage.setItem('raa.workspaceId',workspace.id);},{login,workspace});
 const page=await context.newPage();
 await page.goto(`${uiBase}/app/projects/${software.id}`);
 await page.getByRole('button',{name:'Edit Setup',exact:true}).first().click();
 await page.getByRole('heading',{name:'Template intelligence',exact:true}).waitFor();
 await page.getByRole('button',{name:'Use Recommended Template',exact:true}).click();
 await page.getByText('Template impact preview',{exact:true}).waitFor();
 await page.getByRole('button',{name:'Cancel template change'}).click();
 assert.equal(await page.getByText('Template impact preview',{exact:true}).count(),0);
 await page.getByRole('button',{name:'Use Recommended Template',exact:true}).click();
 await page.getByRole('button',{name:'Apply Template',exact:true}).click();
 await page.getByRole('status').filter({hasText:'All existing chapters'}).waitFor();
 console.log('PASS real browser recommended display, impact preview, cancellation, confirmed application');
 await page.screenshot({path:'phase1-template-browser.png',fullPage:true});
} finally {await browser.close();}




const originalToken=token;
const outsiderEmail=`template-outsider-${crypto.randomUUID()}@example.test`;
await api('/auth/register','POST',{email:outsiderEmail,password,firstName:'Isolated',lastName:'Acceptance',locale:'en'});
const outsider=await api('/auth/login','POST',{email:outsiderEmail,password});token=outsider.accessToken;
for(const [path,method,body] of [[`/projects/${software.id}/template-recommendations`,'GET'],[`/projects/${software.id}/workflow-descriptor`,'GET'],[`/projects/${software.id}/template-impact-preview`,'POST',{templateId:target}],[`/projects/${software.id}/template-selection`,'POST',{templateId:target}]]) {
 const response=await fetch(base+path,{method,headers:{'Content-Type':'application/json',Authorization:`Bearer ${token}`},body:body?JSON.stringify(body):undefined});
 assert.ok([403,404].includes(response.status),`Cross-project request rejected: ${response.status}`);
}
token=originalToken;
console.log('PASS live cross-project recommendations, workflow, preview and application rejection');
