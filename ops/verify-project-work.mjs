import assert from 'node:assert/strict';
import fs from 'node:fs';
const verificationRun=String(Date.now());
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE || 'playwright');
const base=process.env.PROJECT_WORK_API_BASE || 'http://localhost:8101/api/v1';
const ui=process.env.PROJECT_WORK_UI_BASE || 'http://localhost:5174';
let token, browser;
async function request(path,method='GET',body,expected) {
  const response=await fetch(base+path,{method,headers:{...(token?{Authorization:`Bearer ${token}`}:{ }),...(body instanceof FormData?{}:{'Content-Type':'application/json'})},body:body==null?undefined:body instanceof FormData?body:JSON.stringify(body)});
  const text=await response.text();let data;try{data=JSON.parse(text);}catch{data=text;}
  if(expected!=null){assert.equal(response.status,expected,`${method} ${path}: ${JSON.stringify(data)}`);return data;}
  if(!response.ok)throw Object.assign(Error(`${method} ${path}: ${response.status} ${data?.message || ''}`),{status:response.status});
  return data;
}
const pause=ms=>new Promise(resolve=>setTimeout(resolve,ms));
for(let attempt=0;attempt<120;attempt++) {try{const r=await fetch(base+'/report-templates',{signal:AbortSignal.timeout(3000)});if(r.status===401||r.ok)break;}catch{}if(attempt===119)throw Error('Verification backend did not become ready');await pause(1000);}
const email=`project-work-${crypto.randomUUID()}@example.test`,password=`Accept@${crypto.randomUUID()}7`;
await request('/auth/register','POST',{email,password,firstName:'Project',lastName:'Work Acceptance',locale:'en'});
const login=await request('/auth/login','POST',{email,password});token=login.accessToken;assert.ok(token);
const workspace=await request('/workspaces/personal/ensure','POST');
const create=(title,workspaceType,projectType,extra={})=>request(`/workspaces/${workspace.id}/projects`,'POST',{workspaceId:workspace.id,title,workspaceType,...(projectType?{projectType}:{}),...extra});
const getSummary=id=>request(`/projects/${id}/project-intelligence`);
const software=await create('Software Project Work acceptance','ACADEMIC_PROJECT','SOFTWARE_SYSTEM_DEVELOPMENT');
const recommendations=await request(`/projects/${software.id}/template-recommendations`);
const softwareTemplate=recommendations.find(t=>t.recommended&&t.supportedProjectType.includes('SOFTWARE_SYSTEM_DEVELOPMENT'));assert.ok(softwareTemplate);
await request(`/projects/${software.id}/template-impact-preview`,'POST',{templateId:softwareTemplate.templateId});
await request(`/projects/${software.id}/template-selection`,'POST',{templateId:softwareTemplate.templateId});
const report=await request(`/projects/${software.id}/reports/ensure`,'POST');
let summary=await getSummary(software.id);
assert.deepEqual(summary.modules.map(m=>m.key),['OVERVIEW','REQUIREMENTS','SYSTEM_DESIGN','DATABASE','IMPLEMENTATION','TESTING','EVIDENCE']);
assert.equal(summary.overallCompletion,0);const emptyProgress=summary.overallCompletion;
await request(`/projects/${software.id}/research-design`,'PUT',{problemStatement:'Verify persisted, project-scoped operational work using the running application.',objectives:['Demonstrate persisted work and evidence links.'],questions:[],hypotheses:[]});
const testingDestination=summary.modules.find(m=>m.key==='TESTING').linkedReportSections[0];assert.ok(testingDestination);
await request(`/report-sections/${testingDestination.sectionId}`,'PATCH',{content:'Accepted user report content is preserved while project work and templates change.',plainText:'Accepted user report content is preserved while project work and templates change.'});
const research=await create('Quantitative Project Work acceptance','ACADEMIC_RESEARCH',null,{researchType:'QUANTITATIVE_SURVEY',researchAim:'Review the acceptance process',projectBrief:{customDetails:[{label:'Study Population',value:'Acceptance reviewers (planned population)'},{label:'Sampling Technique',value:'A declared sampling plan for this acceptance project'}]}});
await request(`/projects/${research.id}/research-design`,'PUT',{problemStatement:'A saved research problem remains available.',objectives:['Preserve a saved research objective.'],questions:['How is the saved work retained?'],hypotheses:[]});
const coursework=await create('Coursework Project Work acceptance','COURSEWORK',null,{description:'Existing coursework instructions'});
const legacy=await create('Legacy Project Work acceptance','ACADEMIC_PROJECT','SOFTWARE_SYSTEM_DEVELOPMENT',{activeTemplateSource:'CUSTOM_BLANK',projectBrief:{scope:'Legacy scope remains available',coreFeatures:['A planned feature is not implementation evidence'],customDetails:[{label:'System Architecture',value:'Existing legacy architecture notes'},{label:'Technology / Tools',value:'Java and React'}]}});
const foreign=await create('Isolated Project Work acceptance','ACADEMIC_PROJECT','SOFTWARE_SYSTEM_DEVELOPMENT');
const foreignRequirement=await request(`/projects/${foreign.id}/work/requirements`,'POST',{type:'FUNCTIONAL',title:'Other project requirement',description:'Isolated requirement',priority:'MEDIUM',status:'CONFIRMED',source:'USER',required:true,linkedObjectiveIds:[]});
await request(`/projects/${foreign.id}/research-design`,'PUT',{problemStatement:'Foreign project scope',objectives:['Foreign objective'],questions:[],hypotheses:[]});
const foreignReport=await request(`/projects/${foreign.id}/reports/ensure`,'POST');
const foreignSummary=await getSummary(foreign.id);
const researchSummary=await getSummary(research.id);assert.ok(researchSummary.modules.some(m=>m.key==='POPULATION_SAMPLING'));assert.ok(researchSummary.modules.some(m=>m.key==='EVIDENCE'));assert.ok(!researchSummary.modules.some(m=>m.key==='DATABASE'));
const courseworkSummary=await getSummary(coursework.id);assert.ok(courseworkSummary.modules.some(m=>m.key==='BRIEF'));assert.ok(!courseworkSummary.modules.some(m=>m.key==='TESTING'));
const legacySummary=await getSummary(legacy.id);assert.ok(legacySummary.legacyFacts.some(f=>f.value==='Existing legacy architecture notes'));assert.equal(legacySummary.workRecords.length,0);
console.log('PASS software/research/coursework/legacy workflows and saved research information');
// Import a labelled synthetic acceptance fixture through the existing dataset system; no findings are generated.
const csv=new FormData();csv.set('file',new Blob(['review_step,note\nintake,synthetic acceptance row\nsave,synthetic acceptance row\n'],{type:'text/csv'}),'acceptance-fixture.csv');
const imported=await request(`/projects/${research.id}/datasets/import`,'POST',csv);
let preview;
for(let i=0;i<40;i++){try{preview=await request(`/dataset-imports/${imported.importJobId}/preview`);if(preview.columns?.length)break;}catch{}await pause(500);}
assert.ok(preview?.columns?.length);
await request(`/dataset-imports/${imported.importJobId}/confirm`,'POST',{mappings:preview.columns.map(c=>({sourceColumn:c.sourceColumn,proposedVariableName:c.inferredVariableName,targetType:'STRING',measurementLevel:'NOMINAL',ignored:false}))});
const dataset=(await getSummary(research.id)).datasets.find(d=>d.id===imported.datasetId);assert.ok(dataset);assert.equal(dataset.records,2);assert.equal(dataset.variables,2);
console.log('PASS actual dataset record/variable counts and scoped workbench route');
browser=await chromium.launch({headless:true});
try {
 const context=await browser.newContext({viewport:{width:1440,height:1000}});
 await context.addInitScript(({login,workspace})=>{sessionStorage.setItem('raa.accessToken',login.accessToken);sessionStorage.setItem('raa.refreshToken',login.refreshToken);sessionStorage.setItem('raa.user',JSON.stringify(login.user));sessionStorage.setItem('raa.workspaceId',workspace.id);},{login,workspace});
 const page=await context.newPage();page.setDefaultTimeout(60000);
 page.on('pageerror',error=>console.error('Browser error:',error.message));
 page.on('response',response=>{if(response.status()>=400&&response.url().includes('/api/v1/'))console.error('Browser API response:',response.status(),new URL(response.url()).pathname);});
 const goto=id=>page.goto(`${ui}/app/projects/${id}/research`);
 const choose=label=>page.getByRole('navigation',{name:'Project workflow navigation'}).getByRole('button',{name:new RegExp(`^${label} `)}).click();
 const decisionSaved=()=>page.waitForFunction(()=>{
  const form=document.querySelector('form[aria-label="Project Decision Editor"]');
  return form?.querySelector('textarea')?.value==='';
 });
 await goto(software.id);await page.getByRole('navigation',{name:'Project workflow navigation'}).waitFor();
 await choose('Requirements');await page.getByRole('button',{name:'Add Requirement',exact:true}).click();
 await page.getByLabel('Requirement Title',{exact:true}).fill('Persisted functional requirement');await page.getByLabel('Requirement Status',{exact:true}).selectOption('CONFIRMED');await page.getByRole('button',{name:'Save Requirement',exact:true}).click();
 await page.getByRole('heading',{name:/FR-001: Persisted functional requirement/}).waitFor();await page.reload();await page.getByRole('heading',{name:/FR-001: Persisted functional requirement/}).waitFor();
 let requirement=(await getSummary(software.id)).requirements.find(r=>r.title==='Persisted functional requirement');assert.ok(requirement);
 await choose('System Design');await page.getByLabel('Decision Area',{exact:true}).selectOption('System Architecture');await page.getByLabel('Decision / Notes',{exact:true}).fill('A React client uses a Java API with project-scoped persistence.');await page.getByRole('button',{name:'Save Project Decision',exact:true}).click();
 await decisionSaved();await page.getByText('A React client uses a Java API with project-scoped persistence.',{exact:true}).first().waitFor();await page.reload();await page.getByText('A React client uses a Java API with project-scoped persistence.',{exact:true}).first().waitFor();
 await choose('Database');await page.getByLabel('Decision Area',{exact:true}).selectOption('Database Entities');await page.getByLabel('Decision / Notes',{exact:true}).fill('Requirements, work records and project-scoped evidence relationships.');await page.getByRole('button',{name:'Save Project Decision',exact:true}).click();await page.getByText('Requirements, work records and project-scoped evidence relationships.',{exact:true}).first().waitFor();
 await decisionSaved();await choose('Implementation');await page.getByRole('button',{name:'Add Implementation Record',exact:true}).click();await page.getByLabel('Component / Module Title',{exact:true}).fill('Acceptance API module');await page.getByLabel('Technology',{exact:true}).fill('Java / Spring Boot');await page.getByLabel('Implementation Notes',{exact:true}).fill('The acceptance requests exercise persisted work records.');await page.getByLabel('Record Status',{exact:true}).selectOption('IN_PROGRESS');await page.getByRole('button',{name:'Save Record',exact:true}).click();await page.getByRole('heading',{name:/IMP-001: Acceptance API module/}).waitFor();await page.reload();await page.getByRole('heading',{name:/IMP-001: Acceptance API module/}).waitFor();
 await choose('Testing');await page.getByRole('button',{name:'Add Test Case',exact:true}).click();await page.getByLabel('Test Case Title',{exact:true}).fill('Persist a test case through the running UI');await page.getByLabel('Expected Result',{exact:true}).fill('The created record remains after a browser refresh.');assert.equal(await page.getByLabel('Actual Result',{exact:true}).inputValue(),'');assert.equal(await page.getByLabel('Record Status',{exact:true}).inputValue(),'NOT_EXECUTED');await page.getByLabel('Linked Requirement',{exact:true}).selectOption(requirement.id);await page.getByLabel('Linked Report Section',{exact:true}).selectOption(testingDestination.sectionId);await page.getByRole('button',{name:'Save Record',exact:true}).click();await page.getByRole('heading',{name:/TEST-001: Persist a test case/}).waitFor();await page.reload();await page.getByRole('heading',{name:/TEST-001: Persist a test case/}).waitFor();
 const beforeEvidence=await getSummary(software.id);const test=beforeEvidence.workRecords.find(r=>r.kind==='TEST_CASE');assert.equal(test.status,'NOT_EXECUTED');assert.equal(test.actualResult,'');
 const input={kind:'TEST_CASE',title:'Invalid automatic pass',description:'',status:'PASSED',required:true,testType:'SYSTEM',expectedResult:'Expected',actualResult:'',evidenceIds:[]};await request(`/projects/${software.id}/work/records`,'POST',input,400);
 const screenshot=await page.screenshot();const upload=new FormData();upload.set('file',new Blob([screenshot],{type:'image/png'}),'project-work-acceptance.png');upload.set('evidenceType','TEST_RESULT');upload.set('caption','Observed acceptance: stored test case after browser refresh');upload.set('sectionId',testingDestination.sectionId);
 const evidence=await request(`/projects/${software.id}/evidence/upload`,'POST',upload);
 await page.reload();await page.getByRole('button',{name:'Edit TEST-001',exact:true}).click();await page.getByLabel('Actual Result',{exact:true}).fill('The create request returned success and the saved test case remained after browser refresh.');await page.getByLabel('Record Status',{exact:true}).selectOption('PASSED');await page.getByLabel(/Observed acceptance: stored test case after browser refresh/).check();await page.getByRole('button',{name:'Save Record',exact:true}).click();await page.getByRole('heading',{name:/TEST-001: Persist a test case/}).waitFor();
 summary=await getSummary(software.id);assert.equal(summary.evidence.length,1);assert.equal(summary.workRecords.find(r=>r.id===test.id).status,'PASSED');assert.ok(summary.modules.find(m=>m.key==='TESTING').completionPercent>beforeEvidence.modules.find(m=>m.key==='TESTING').completionPercent);assert.ok(summary.overallCompletion>emptyProgress);
 console.log('PASS browser create/save/refresh for requirements, architecture, database, implementation and tests; evidence changes progress');
 const route=summary.modules.find(m=>m.key==='TESTING').linkedReportSections[0].targetRoute;await page.getByRole('link',{name:'Open Report Section',exact:true}).first().click();await page.waitForURL(url=>url.pathname.includes(`/projects/${software.id}/report`));assert.ok(page.url().includes(`sectionId=${testingDestination.sectionId}`));assert.ok(page.url().includes(`reportId=${report.id}`));
 await goto(software.id);await choose('Testing');
 fs.mkdirSync('docs/verification',{recursive:true});
 for(const width of [1600,1280,768,375]) {
  await page.setViewportSize({width,height:900});
  await page.getByRole('heading',{name:'Testing',exact:true}).waitFor();
  await page.waitForFunction(()=>innerWidth>=1200 || !document.querySelector('.sidebar:not(.open)') || document.querySelector('.sidebar:not(.open)').getBoundingClientRect().right<=0);
  const bounds=await page.locator('.project-work').boundingBox();
  assert.ok(bounds&&bounds.x>=0&&bounds.x+bounds.width<=width+1,`Project Work content clipped at ${width}px: ${JSON.stringify(bounds)}`);
  const overflow=await page.evaluate(()=>document.documentElement.scrollWidth>window.innerWidth+1);
  assert.equal(overflow,false,`Horizontal page overflow at ${width}px`);
  if(width===1600||width===375) {
   await page.getByRole('heading',{name:'Testing',exact:true}).scrollIntoViewIfNeeded();
   await page.screenshot({path:`docs/verification/phase2-project-work-${width}-${verificationRun}.png`,fullPage:true});
  }
 }
 console.log('PASS desktop/laptop/tablet/mobile navigation and no horizontal page overflow');
 await page.setViewportSize({width:1280,height:1000});await goto(research.id);await choose('Study Setup');await page.waitForFunction(text=>[...document.querySelectorAll('input,textarea')].some(e=>e.value===text),'Preserve a saved research objective.');await choose('Population');await page.waitForFunction(text=>[...document.querySelectorAll('input,textarea')].some(e=>e.value===text),'Acceptance reviewers (planned population)');await choose('Dataset');await page.getByRole('heading',{name:dataset.name,exact:true}).first().waitFor();const dataLink=page.getByRole('link',{name:'Open Dataset',exact:true}).first();await dataLink.click();await page.waitForURL(url=>url.searchParams.get('datasetId')===dataset.id);await page.getByRole('heading',{name:dataset.name,exact:true}).waitFor();
 await goto(coursework.id);const courseNav=page.getByRole('navigation',{name:'Project workflow navigation'});await courseNav.waitFor();assert.equal(await courseNav.getByRole('button',{name:/^Database /}).count(),0);assert.equal(await courseNav.getByRole('button',{name:/^Brief /}).count(),1);
 await goto(legacy.id);await page.getByRole('navigation',{name:'Project workflow navigation'}).waitFor();await page.getByText('Existing legacy architecture notes',{exact:true}).first().waitFor({state:'attached'});
 console.log('PASS saved research/objective/sampling/dataset access, coursework adaptation and legacy project data');
 // Phase 1 application changes the descriptor without removing Phase 2 records or report content.
 const courseTemplate=recommendations.find(t=>t.templateName==='Generic Coursework Document');assert.ok(courseTemplate);
 await request(`/projects/${software.id}/template-impact-preview`,'POST',{templateId:courseTemplate.templateId});await request(`/projects/${software.id}/template-selection`,'POST',{templateId:courseTemplate.templateId});await goto(software.id);await page.getByRole('navigation',{name:'Project workflow navigation'}).getByRole('button',{name:/^Brief /}).waitFor();const afterChange=await getSummary(software.id);assert.equal(afterChange.requirements.length,1);assert.equal(afterChange.workRecords.length,2);
 const savedSections=await request(`/report-chapters/${testingDestination.chapterId}/sections`);assert.ok(JSON.stringify(savedSections).includes('Accepted user report content is preserved'));
 await request(`/projects/${software.id}/template-impact-preview`,'POST',{templateId:softwareTemplate.templateId});await request(`/projects/${software.id}/template-selection`,'POST',{templateId:softwareTemplate.templateId});await page.reload();await page.getByRole('navigation',{name:'Project workflow navigation'}).getByRole('button',{name:/^Testing /}).waitFor();assert.equal((await getSummary(software.id)).requirements[0].id,requirement.id);
 console.log('PASS template change updates modules and progress contracts without deleting records/report content');
 const foreignSection=foreignSummary.reportSections[0].sectionId;
 const ownValid={kind:'TEST_CASE',title:'Cross-project rejected fixture',description:'',status:'NOT_EXECUTED',required:true,testType:'SYSTEM',expectedResult:'',actualResult:'',evidenceIds:[]};
 for(const body of [{...ownValid,linkedRequirementId:foreignRequirement.id},{...ownValid,linkedObjectiveId:foreignSummary.objectives[0].id},{...ownValid,linkedReportSectionId:foreignSection}])await request(`/projects/${software.id}/work/records`,'POST',body,403);
 await request(`/projects/${foreign.id}/work/records`,'POST',{...ownValid,evidenceIds:[evidence.id]},403);
 const original=token,outsiderEmail=`outsider-${crypto.randomUUID()}@example.test`;await request('/auth/register','POST',{email:outsiderEmail,password,firstName:'Isolated',lastName:'User',locale:'en'});const outsider=await request('/auth/login','POST',{email:outsiderEmail,password});token=outsider.accessToken;
 for(const path of [`/projects/${software.id}/project-intelligence`,`/projects/${software.id}/work/requirements`,`/projects/${software.id}/work/records`]) {try{await request(path);throw Error('Unrelated access unexpectedly succeeded');}catch(error){assert.ok([403,404].includes(error.status),`${path}: ${error.message}`);}}
 token=original;assert.ok(foreignReport.id);assert.ok(route.includes(software.id));
 console.log('PASS cross-project requirement/objective/evidence/report links and unauthorized project reads rejected');
} catch (error) {
 fs.mkdirSync('.local-acceptance',{recursive:true});
 const page=browser.contexts()[0]?.pages()[0];
 if(page) {
  await page.screenshot({path:`.local-acceptance/project-work-failure-${Date.now()}-${process.pid}.png`,fullPage:true}).catch(screenshotError=>console.error('Failure screenshot unavailable:',screenshotError.message));
  console.error('Browser failure context',await page.locator('label').allTextContents());
 }
 throw error;
} finally { await browser.close(); }
