import assert from 'node:assert/strict';
const base=process.env.STATS_API_BASE||'http://localhost:8105/api/v1';let token;
async function call(path,method='GET',body,raw=false){const r=await fetch(base+path,{method,signal:AbortSignal.timeout(90000),headers:{...(token?{Authorization:`Bearer ${token}`} :{}),...(!raw?{'Content-Type':'application/json'}:{})},body:body==null?undefined:raw?body:JSON.stringify(body)});const text=await r.text();const data=text?JSON.parse(text):null;assert.ok(r.ok,`${method} ${path}: ${r.status} ${JSON.stringify(data)}`);return data;}
const credentials={email:`statistics-${crypto.randomUUID()}@example.test`,password:`Accept@${crypto.randomUUID()}7`};
await call('/auth/register','POST',{...credentials,firstName:'Statistical',lastName:'Acceptance',locale:'en'});const login=await call('/auth/login','POST',credentials);token=login.accessToken;
const ws=await call('/workspaces/personal/ensure','POST');const project=await call(`/workspaces/${ws.id}/projects`,'POST',{title:'Deterministic statistics acceptance',workspaceType:'ACADEMIC_PROJECT',projectType:'RESEARCH_BASED_PROJECT'});
await call(`/projects/${project.id}/research-design`,'PUT',{problemStatement:'Verify measured statistical execution.',objectives:['Compare known measurements'],questions:[],hypotheses:[]});
const objective=(await call(`/projects/${project.id}/analysis-intelligence`)).objectives[0];
async function dataset(csv,mappings){const form=new FormData();form.append('file',new Blob([csv],{type:'text/csv'}),'fixture.csv');const start=await call(`/projects/${project.id}/datasets/import`,'POST',form,true);await call(`/dataset-imports/${start.importJobId}/confirm`,'POST',{mappings});await call(`/datasets/${start.datasetId}/validate`,'POST');const vars=await call(`/datasets/${start.datasetId}/variables`);return {id:start.datasetId,vars};}
const mapping=(sourceColumn,targetType,measurementLevel)=>({sourceColumn,proposedVariableName:sourceColumn,targetType,measurementLevel,ignored:false});
async function plan(ds,method){return call(`/projects/${project.id}/analysis-runs`,'POST',{objectiveId:objective.objectiveId,datasetId:ds.id,title:method+' acceptance',analysisType:method,parametersJson:JSON.stringify({variableIds:ds.vars.slice(0,2).map(v=>v.id),missingDataPolicy:'EXCLUDE_ANALYSIS_BY_ANALYSIS',alpha:.05,paired:false})});}
const near=(actual,expected)=>assert.ok(Math.abs(actual-expected)<1e-8,`${actual} != ${expected}`);
let csv='first,second\n';for(let i=0;i<2;i++)for(let j=0;j<2;j++)for(let n=0;n<(i===j?20:10);n++)csv+=`G${i},H${j}\n`;
const chi=await dataset(csv,[mapping('first','STRING','NOMINAL'),mapping('second','STRING','NOMINAL')]);
const advice=await call(`/projects/${project.id}/statistical-recommendation/dataset`,'POST',{datasetId:chi.id,variableIds:chi.vars.map(v=>v.id),intent:'ASSOCIATION',paired:false});assert.equal(advice.recommendedMethod,'CHI_SQUARE');
const chiRun=await plan(chi,'CHI_SQUARE');const chiResult=await call(`/analysis-runs/${chiRun.id}/execute`,'POST');const c=JSON.parse(chiResult.resultPayloadJson);assert.deepEqual(c.observed,[[20,10],[10,20]]);near(c.statistic,6.666666666666667);assert.equal(c.df,1);near(c.pValue,.0098232745);assert.ok(chiResult.datasetRevisionId);
await call(`/projects/${project.id}/findings`,'POST',{analysisResultIds:[chiResult.id],type:'OTHER',title:'Verified contingency result',findingText:chiResult.resultPayloadJson,origin:'USER'});
console.log('LIVE CHI-SQUARE VERIFIED',JSON.stringify(c));
const tt=await dataset('score,group\n1,A\n2,A\n3,A\n4,B\n5,B\n6,B\n',[mapping('score','DECIMAL','RATIO'),mapping('group','STRING','NOMINAL')]);const tAdvice=await call(`/projects/${project.id}/statistical-recommendation/dataset`,'POST',{datasetId:tt.id,variableIds:tt.vars.map(v=>v.id),intent:'COMPARE_GROUPS',paired:false});assert.equal(tAdvice.recommendedMethod,'T_TEST');
const tr=await plan(tt,'T_TEST');const tResult=await call(`/analysis-runs/${tr.id}/execute`,'POST');const t=JSON.parse(tResult.resultPayloadJson);near(t.statistic,-3.674234614);near(t.df,4);near(t.pValue,.0213116411);assert.ok(tResult.datasetRevisionId);console.log('LIVE T-TEST VERIFIED',JSON.stringify(t));
const same=await call(`/analysis-runs/${(await plan(tt,'T_TEST')).id}/execute`,'POST');assert.equal(same.datasetRevisionId,tResult.datasetRevisionId);
await call(`/datasets/${tt.id}/variables`,'POST',{variableName:'new_nullable_column',label:'Schema changed after analysis',type:'STRING',measurementLevel:'NOMINAL',nullable:true});await call(`/datasets/${tt.id}/validate`,'POST');const fresh=await call(`/analysis-runs/${(await plan(tt,'T_TEST')).id}/execute`,'POST');assert.notEqual(fresh.datasetRevisionId,tResult.datasetRevisionId);const old=(await call(`/analysis-runs/${tr.id}/results`))[0];assert.equal(old.resultPayloadJson,tResult.resultPayloadJson);const status=await call(`/analysis-runs/${tr.id}/revision-status`);assert.equal(status.stale,true);console.log('LIVE REVISION IMMUTABILITY AND DEDUP VERIFIED',JSON.stringify(status));

async function rejected(path,body){const r=await fetch(base+path,{method:'POST',headers:{Authorization:`Bearer ${token}`,'Content-Type':'application/json'},body:JSON.stringify(body)});assert.ok([400,403,404,409].includes(r.status),`Expected rejection for ${path}, got ${r.status}`);}
const other=await call(`/workspaces/${ws.id}/projects`,'POST',{title:'Isolation fixture',workspaceType:'ACADEMIC_PROJECT',projectType:'RESEARCH_BASED_PROJECT'});
await rejected(`/projects/${other.id}/analysis-runs`,{datasetId:tt.id,title:'Cross-project attack',analysisType:'T_TEST'});
await rejected(`/projects/${other.id}/findings`,{analysisResultIds:[tResult.id],type:'OTHER',title:'Invalid',findingText:'Must fail'});
await rejected(`/analysis-runs/${(await plan(tt,'T_TEST')).id}/complete`,{summary:'Fabricated',resultPayloadJson:'{}',generatedBy:'AI_GENERATED'});
console.log('LIVE CROSS-PROJECT AND AI ORIGIN REJECTION VERIFIED');
if(process.env.STATS_UI_BASE){
 const {chromium}=await import(process.env.PLAYWRIGHT_MODULE||'file:///D:/gnfs-simulator/node_modules/playwright/index.mjs');
 const browser=await chromium.launch({headless:true});
 try {
  const context=await browser.newContext();await context.addInitScript(({login,ws})=>{sessionStorage.setItem('raa.accessToken',login.accessToken);sessionStorage.setItem('raa.refreshToken',login.refreshToken);sessionStorage.setItem('raa.user',JSON.stringify(login.user));sessionStorage.setItem('raa.workspaceId',ws.id);},{login,ws});
  const page=await context.newPage();page.setDefaultTimeout(60000);
  await page.goto(`${process.env.STATS_UI_BASE}/app/projects/${project.id}/analysis?objectiveId=${objective.objectiveId}&datasetId=${tt.id}`);
  const card=page.locator(`#objective-${objective.objectiveId}`);await card.getByLabel('Choose dataset').waitFor();
  assert.equal(await card.getByLabel('Statistical method').inputValue(),'');
  const oldRun=card.locator('details').filter({hasText:tr.id});if(!await oldRun.evaluate(e=>e.open))await oldRun.locator('summary').click();await oldRun.getByText('Dataset changed after this analysis. Re-run analysis.',{exact:true}).waitFor();
  await oldRun.getByText('Analysis revision: R1 / Current dataset revision: R2',{exact:true}).waitFor();
  console.log('LIVE BROWSER REVISION STALENESS VERIFIED');
  await card.getByLabel('score (RATIO)',{exact:true}).check();await card.getByLabel('group (NOMINAL)',{exact:true}).check();
  await card.getByLabel('Analysis intent').selectOption('COMPARE_GROUPS');await card.getByRole('button',{name:'Get backend recommendation',exact:true}).click();
  await page.waitForFunction(()=>document.querySelector('select') && [...document.querySelectorAll('select')].some(e=>e.value==='T_TEST'));
  assert.equal(await card.getByLabel('Statistical method').inputValue(),'T_TEST');
  await card.getByRole('button',{name:'Create objective analysis plan',exact:true}).click();
  await card.getByRole('button',{name:'Execute analysis',exact:true}).click();await card.getByRole('heading',{name:'Welch Independent-Samples T-Test',exact:true}).last().waitFor();
  await card.getByRole('button',{name:'Create finding for review',exact:true}).last().click();await card.getByText('Finding saved for review.',{exact:true}).waitFor();
  await page.screenshot({path:'.local-acceptance/statistical-objective-workflow.png',fullPage:true});
  console.log('LIVE BROWSER OBJECTIVE PLAN, RECOMMENDATION, EXECUTION AND FINDING VERIFIED');
 } finally {await browser.close();}
}
console.log('LIVE STATISTICAL ACCEPTANCE PASSED');
