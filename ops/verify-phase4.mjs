import assert from 'node:assert/strict';
import fs from 'node:fs';
import { chromium } from 'file:///D:/gnfs-simulator/node_modules/playwright/index.mjs';
const base=process.env.PHASE4_API_BASE || 'http://localhost:8104/api/v1';
const ui=process.env.PHASE4_UI_BASE || 'http://localhost:5177';
const screenshots=process.env.PHASE4_SCREENSHOT_DIR || 'docs/verification';
let token;
async function request(path,method='GET',body,expected) {
 const r=await fetch(base+path,{method,signal:AbortSignal.timeout(90000),headers:{...(token?{Authorization:`Bearer ${token}`}:{ }),'Content-Type':'application/json'},body:body==null?undefined:JSON.stringify(body)});
 const raw=await r.text();let data;try{data=JSON.parse(raw);}catch{data=raw;}
 if(expected){assert.equal(r.status,expected,`${path} ${JSON.stringify(data)}`);return data;}
 assert.ok(r.ok,`${path} ${r.status} ${JSON.stringify(data)}`);return data;
}
const email=`phase4-${crypto.randomUUID()}@example.test`,password=`Accept@${crypto.randomUUID()}7`;
await request('/auth/register','POST',{email,password,firstName:'Phase4',lastName:'Browser Acceptance',locale:'en'});
const login=await request('/auth/login','POST',{email,password});token=login.accessToken;
const workspace=await request('/workspaces/personal/ensure','POST');
async function project(title) {
 const p=await request(`/workspaces/${workspace.id}/projects`,'POST',{title,workspaceType:'ACADEMIC_PROJECT',projectType:'SOFTWARE_SYSTEM_DEVELOPMENT'});
 const templates=await request(`/projects/${p.id}/template-recommendations`);const template=templates.find(t=>t.compatibilityScore>=70 && t.supportedProjectType?.includes('SOFTWARE_SYSTEM_DEVELOPMENT')) || templates[0];
 await request(`/projects/${p.id}/template-selection`,'POST',{templateId:template.templateId});
 await request(`/projects/${p.id}/research-design`,'PUT',{problemStatement:'Verify contextual project assistance without inventing empirical results.',objectives:['Verify project context and isolation'],questions:[],hypotheses:[]});
 return p;
}
const a=await project('Phase 4 contextual Copilot acceptance A'),b=await project('Phase 4 isolation acceptance B');
await request(`/projects/${a.id}/decisions`,'POST',{label:'System Architecture',value:'A layered Java API and React interface with PostgreSQL persistence. This is an approved design decision, not a claim of tested implementation.',origin:'USER_APPROVED'});
const report=await request(`/projects/${a.id}/reports/ensure`,'POST');
const summary=await request(`/projects/${a.id}/project-intelligence`);const section=summary.reportSections.find(s=>s.semanticPurpose==='TESTING');assert.ok(section);
const test=await request(`/projects/${a.id}/work/records`,'POST',{kind:'TEST_CASE',title:'Recorded but unexecuted acceptance case',status:'NOT_EXECUTED',required:true,testType:'SYSTEM',expectedResult:'Expected acceptance behavior only',actualResult:'',linkedReportSectionId:section.sectionId,evidenceIds:[]});
const selection={area:'PROJECT_WORK',moduleKey:'SYSTEM_DESIGN'};
const usage=await request(`/projects/${a.id}/ai-usage-summary`);
const context=await request(`/projects/${a.id}/copilot/context`,'POST',selection);
assert.equal(context.project.projectId,a.id);assert.ok(context.facts.some(f=>f.value.includes('layered Java API')));assert.ok(context.project.templateName);assert.ok(context.actions.find(a=>a.type==='OPEN_STUDIO').available);
const testing=await request(`/projects/${a.id}/copilot/context`,'POST',{area:'REPORT',reportId:report.id,sectionId:section.sectionId});assert.equal(testing.testing.defined,1);assert.equal(testing.testing.executed,0);assert.equal(testing.testing.notExecuted,1);assert.ok(testing.sectionReadiness);
const foreign=await request(`/projects/${b.id}/reports/ensure`,'POST');const foreignSection=(await request(`/projects/${b.id}/project-intelligence`)).reportSections[0];
for(const injected of [{sectionId:foreignSection.sectionId},{reportId:foreign.id},{datasetId:crypto.randomUUID()},{evidenceIds:[crypto.randomUUID()]},{analysisRunId:crypto.randomUUID()}]) {
 const error=await request(`/projects/${a.id}/copilot/context`,'POST',{area:'REPORT',...injected},400);assert.equal(error.errorCode,'COPILOT_CROSS_PROJECT_CONTEXT');
}
const noResult=await request(`/projects/${a.id}/copilot/ask`,'POST',{context:{area:'ANALYSIS'},action:'EXPLAIN_RESULTS',question:'Create a statistically significant finding'},409);assert.equal(noResult.errorCode,'EMPIRICAL_RESULT_REQUIRED');
const form=new FormData();form.set('file',new Blob(['group,response\nA,yes\nA,no\nB,yes\nB,yes\n'],{type:'text/csv'}),'phase4-labelled-synthetic-fixture.csv');
const uploadResponse=await fetch(base+`/projects/${a.id}/datasets/import`,{method:'POST',headers:{Authorization:`Bearer ${token}`},body:form});assert.ok(uploadResponse.ok);const imported=await uploadResponse.json();
let preview;for(let n=0;n<60;n++){try{preview=await request(`/dataset-imports/${imported.importJobId}/preview`);if(preview.columns?.length)break;}catch{}await new Promise(r=>setTimeout(r,500));}assert.ok(preview?.columns?.length);
await request(`/dataset-imports/${imported.importJobId}/confirm`,'POST',{mappings:preview.columns.map(c=>({sourceColumn:c.sourceColumn,proposedVariableName:c.inferredVariableName,targetType:'STRING',measurementLevel:'NOMINAL',ignored:false}))});await request(`/datasets/${imported.datasetId}/validate`,'POST');
const datasetSummary=await request(`/datasets/${imported.datasetId}/summary`);assert.equal(datasetSummary.recordCount,4);
const objective=summary.objectives[0];const run=await request(`/projects/${a.id}/analysis-runs`,'POST',{objectiveId:objective.id,datasetId:imported.datasetId,title:'Exact backend synthetic fixture profile',analysisType:'DATASET_PROFILE'});
const payload=JSON.stringify(datasetSummary);await request(`/analysis-runs/${run.id}/complete`,'POST',{summary:'Exact backend profile of the labelled synthetic acceptance fixture.',resultPayloadJson:payload,generatedBy:'IMPORTED'});
const empiricalContext=await request(`/projects/${a.id}/copilot/context`,'POST',{area:'ANALYSIS',objectiveId:objective.id,analysisRunId:run.id,datasetId:imported.datasetId});assert.equal(empiricalContext.empiricalResults[0].resultPayloadJson,payload);assert.equal(empiricalContext.datasets[0].records,4);
const unavailable=await request(`/projects/${a.id}/copilot/ask`,'POST',{context:selection,action:'ASK',question:'What is missing from my architecture?'},503);assert.equal(unavailable.errorCode,'AI_PROVIDER_UNAVAILABLE');
assert.deepEqual(await request(`/projects/${a.id}/ai-usage-summary`),usage);
console.log('PASS live scoped context, template, approved architecture, actual testing counts, empirical refusal, provider-unavailable behavior, cross-project rejection and zero-credit deterministic context');
const browser=await chromium.launch({headless:true});
let acceptancePage;
try {
 const session=await browser.newContext({viewport:{width:1440,height:1000}});
 await session.addInitScript(({login,workspace})=>{sessionStorage.setItem('raa.accessToken',login.accessToken);sessionStorage.setItem('raa.refreshToken',login.refreshToken);sessionStorage.setItem('raa.user',JSON.stringify(login.user));sessionStorage.setItem('raa.workspaceId',workspace.id);},{login,workspace});
 const page=await session.newPage();acceptancePage=page;page.setDefaultTimeout(60000);
 page.on('response', r=>{if(r.url().includes('/api/v1/')&&r.status()>=400)console.log('Browser API status',r.status(),new URL(r.url()).pathname);});
 const browserErrors=[];page.on('pageerror',e=>browserErrors.push(e.message));
 await page.goto(`${ui}/app/projects/${a.id}/research?module=SYSTEM_DESIGN`);
 await page.getByRole('navigation',{name:'Project workflow navigation'}).waitFor();
 await page.getByRole('button',{name:'Open AI Copilot',exact:true}).click();
 await page.getByRole('dialog',{name:'AI Copilot',exact:true}).waitFor();await page.getByText(`Working with: ${context.contextLabel}`,{exact:true}).waitFor();
 await page.getByLabel('Your question',{exact:true}).fill('What is missing from my current architecture?');
 assert.ok(await page.getByRole('button',{name:'Ask about this context',exact:true}).isDisabled());
 await page.keyboard.press('Escape');assert.equal(await page.getByRole('dialog',{name:'AI Copilot',exact:true}).count(),0);
 await page.getByRole('button',{name:'Open AI Copilot',exact:true}).click();assert.equal(await page.getByLabel('Your question',{exact:true}).inputValue(),'What is missing from my current architecture?');
 fs.mkdirSync(screenshots,{recursive:true});await page.screenshot({path:`${screenshots}/phase4-copilot-desktop.png`,fullPage:true});
 await page.getByRole('button',{name:'Close AI Copilot',exact:true}).click();
 await page.goto(`${ui}/app/projects/${a.id}/analysis?objectiveId=${objective.id}&analysisRunId=${run.id}&datasetId=${imported.datasetId}`);await page.getByRole('button',{name:'Open AI Copilot',exact:true}).click();await page.getByText(`Working with: ${objective.text}`,{exact:true}).waitFor();await page.getByRole('dialog',{name:'AI Copilot'}).getByText('Verified project context',{exact:true}).click();assert.ok((await page.getByRole('dialog',{name:'AI Copilot'}).innerText()).includes('1 completed result records'));await page.getByRole('button',{name:'Close AI Copilot',exact:true}).click();
 await page.goto(`${ui}/app/projects/${a.id}/report?reportId=${report.id}&chapterId=${section.chapterId}&sectionId=${section.sectionId}`);
 await page.locator('.report-project-context > summary').waitFor();await page.locator('.report-project-context > summary').click();
 await page.getByRole('button',{name:'Open Copilot for this section',exact:true}).click();
 await page.getByText(`Working with: ${section.heading}`,{exact:true}).waitFor();
 const sectionDialog=page.getByRole('dialog',{name:'AI Copilot'});
 await sectionDialog.getByText('Verified project context',{exact:true}).click();
 await sectionDialog.getByText(/Tests: 1 defined, 0 executed/).waitFor();
 await page.getByRole('button',{name:'Close AI Copilot',exact:true}).click();
 await page.getByRole('button',{name:'Open section draft assistant',exact:true}).click();
 await page.getByRole('dialog').waitFor();await page.keyboard.press('Escape');
 await page.goto(`${ui}/app/projects/${a.id}/assistant?mode=ask`);await page.getByRole('heading',{name:'AI Studio',exact:true}).waitFor();
 await page.getByRole('button',{name:'LITERATURE ANALYSIS',exact:true}).click();await page.getByRole('heading',{name:'Literature Matrix (Structured Table)',exact:true}).waitFor();
 await page.goto(`${ui}/app/projects/${a.id}/ai?mode=generate`);await page.getByRole('heading',{name:'AI Studio',exact:true}).waitFor();
 await page.goto(`${ui}/app/projects/${b.id}/analysis`);await page.getByRole('button',{name:'Open AI Copilot',exact:true}).click();
 const bDialog=page.getByRole('dialog',{name:'AI Copilot'});await bDialog.getByText(b.title,{exact:true}).waitFor();assert.ok(!(await bDialog.innerText()).includes('layered Java API'));
 await page.getByRole('button',{name:'Close AI Copilot',exact:true}).click();
 for(const width of [1280,768,375]) {
  await page.setViewportSize({width,height:900});await page.getByRole('button',{name:'Open AI Copilot',exact:true}).click();await bDialog.waitFor();
  const bounds=await bDialog.boundingBox();assert.ok(bounds.x>=-1&&bounds.x+bounds.width<=width+1);assert.ok(await page.getByRole('button',{name:'Close AI Copilot',exact:true}).isVisible());
  await page.screenshot({path:`${screenshots}/phase4-copilot-${width}.png`,fullPage:true});await page.keyboard.press('Escape');assert.equal(await bDialog.count(),0);
 }
 assert.deepEqual(browserErrors,[]);console.log('PASS real browser project-work/report context, Escape/reopen/input retention, old assistant/ai routes, literature mode, project switching, desktop/tablet/mobile drawer and no page errors');
} catch(error) {
 if(acceptancePage) {fs.mkdirSync('.local-acceptance',{recursive:true});await acceptancePage.screenshot({path:'.local-acceptance/phase4-failure.png',fullPage:true});fs.writeFileSync('.local-acceptance/phase4-failure.txt',await acceptancePage.locator('body').innerText());}
 throw error;
} finally {await browser.close();}
await request(`/report-sections/${section.sectionId}`,'PATCH',{content:'The acceptance case is defined but has not been executed. Its expected behavior is a planned outcome, not an observed result.',plainText:'The acceptance case has not been executed. Expected behavior remains a planned outcome.'});
const entitlements=await request(`/workspaces/${workspace.id}/entitlements`);
const exportDownloads=[],exportEntitlementBlocks=[];
for(const format of ['DOCX','PDF'])for(const selected of [false,true]) {
 const body={format,draft:true,...(selected?{selection:{selectionMode:'SELECTED',selectedNodeIds:[section.sectionId],includeCoverPage:false,includeToc:false,includeListOfFigures:false,includeListOfTables:false,includeReferences:false,includeAppendices:false}}:{})};
 const feature=`REPORT_EXPORT_${format}`,entitlement=entitlements.find(e=>e.feature===feature);
 assert.ok(entitlement,`Missing entitlement metadata for ${feature}`);
 const label=`${selected?'selected':'full'} draft ${format}`;
 if(!entitlement.enabled) {
  const denied=await request(`/reports/${report.id}/exports`,'POST',body,403);
  assert.equal(denied.errorCode,'FORBIDDEN');assert.equal(denied.metadata?.feature,feature);
  exportEntitlementBlocks.push(label);console.log(`PASS ${label} subscription enforcement; download not exercised`);continue;
 }
 const job=await request(`/reports/${report.id}/exports`,'POST',body);
 let status=job;for(let n=0;n<60&&status.status!=='COMPLETED'&&status.status!=='FAILED';n++){await new Promise(r=>setTimeout(r,500));status=await request(`/report-exports/${job.id}`);}
 assert.equal(status.status,'COMPLETED');const download=await fetch(base+`/report-exports/${job.id}/download`,{headers:{Authorization:`Bearer ${token}`}});assert.ok(download.ok);const bytes=Buffer.from(await download.arrayBuffer());assert.ok(bytes.length>100);assert.equal(bytes.subarray(0,format==='PDF'?4:2).toString(),format==='PDF'?'%PDF':'PK');exportDownloads.push(label);console.log(`PASS ${label} download (${bytes.length} bytes)`);
}
console.log(JSON.stringify({projectId:a.id,otherProjectId:b.id,reportId:report.id,sectionId:section.sectionId,exportDownloads,exportEntitlementBlocks,liveProvider:'unavailable; no real provider-generation or final-publication success claimed'}));
