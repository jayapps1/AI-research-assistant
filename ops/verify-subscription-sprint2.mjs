import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {writeFile} from 'node:fs/promises';
const base=process.env.SPRINT2_API_BASE || 'http://127.0.0.1:8192/api/v1';
assert.ok(['127.0.0.1','localhost'].includes(new URL(base).hostname),'Disposable acceptance requires a loopback API');
const results=[];
function sql(statement){return execFileSync('C:/Program Files/PostgreSQL/18/bin/psql.exe',['-X','-h','127.0.0.1','-p','5546','-U','phase6','-d','research_subscription_sprint2_live','-w','-At','-v','ON_ERROR_STOP=1','-c',statement],{encoding:'utf8',stdio:['ignore','pipe','pipe']}).trim();}
function uuid(value){assert.match(value,/^[0-9a-f-]{36}$/i);return value;}
async function request(path,method='GET',body,token,expected=200){
 const form=body instanceof FormData;
 const r=await fetch(base+path,{method,signal:AbortSignal.timeout(60000),headers:{...(!form?{'Content-Type':'application/json'}:{}),...(token?{Authorization:`Bearer ${token}`}:{})},body:body===undefined?undefined:form?body:JSON.stringify(body)});
 let data;try{data=await r.json();}catch{data={};}
 assert.equal(r.status,expected,`${method} ${path} returned ${r.status} (${data.code || 'no code'})`);return data;
}
async function account(domain='example.test'){const email=`sprint2-${crypto.randomUUID()}@${domain}`,password=`Disposable@${crypto.randomUUID()}7`;
 await request('/auth/register','POST',{email,password,firstName:'Sprint2',lastName:'Disposable',locale:'en'},undefined,201);
 const login=await request('/auth/login','POST',{email,password});const token=login.accessToken;
 const w=await request('/workspaces/personal/ensure','POST',undefined,token);uuid(w.id);return {token,w};}
const accountA=await account();const {token,w}=accountA;
const path=`/workspaces/${w.id}/billing`;
function paidFixture(code){assert.ok(['STUDENT','PRO'].includes(code));sql(`update workspace_subscriptions set plan_id=(select id from subscription_plans where code='${code}'),billing_interval='MONTHLY',access_source='PAID',status='ACTIVE',current_period_start=now(),current_period_end=now()+interval '1 month',cancel_at=null,cancelled_at=null,auto_renew=false where workspace_id='${w.id}' and status='ACTIVE'`);}
paidFixture('STUDENT');
let state=await request(path+'/subscription','GET',undefined,token);assert.equal(state.planCode,'STUDENT');assert.equal(state.renewalMode,'MANUAL');assert.equal(state.autoRenew,false);
const end=state.currentPeriodEnd;
state=await request(path+'/cancel','POST',undefined,token);assert.equal(state.status,'ACTIVE');assert.equal(state.cancelAt,end);
state=await request(path+'/undo-cancellation','POST',undefined,token);assert.equal(state.cancellationScheduled,false);assert.equal(state.currentPeriodEnd,end);
state=await request(path+'/cancel','POST',undefined,token);assert.equal(state.status,'ACTIVE');
const p=await request(`/workspaces/${w.id}/projects`,'POST',{title:'Sprint 2 retained project',workspaceType:'ACADEMIC_RESEARCH'},token,201);uuid(p.id);
const upload=new FormData();upload.append('file',new Blob(['Disposable retained research source.'],{type:'text/plain'}),'retained.txt');
const document=await request(`/projects/${p.id}/documents`,'POST',upload,token,201);uuid(document.id);
const ids={report:crypto.randomUUID(),dataset:crypto.randomUUID(),reference:crypto.randomUUID()};
const owner=uuid(sql(`select owner_id from workspaces where id='${w.id}'`));
sql(`insert into research_reports(id,project_id,title,type,status,citation_style,origin,created_by,revision_number) values('${ids.report}','${p.id}','Retained report','RESEARCH_REPORT','DRAFT','APA_7','USER','${owner}',1); insert into research_datasets(id,project_id,name,source_type,status,origin,created_by) values('${ids.dataset}','${p.id}','Retained dataset','MANUAL','DRAFT','USER','${owner}'); insert into reference_entries(id,type,title,metadata_status,origin,created_by) values('${ids.reference}','REPORT','Retained reference','PARTIAL','USER','${owner}'); insert into project_references(id,project_id,reference_id,citation_key,status,added_by) values(gen_random_uuid(),'${p.id}','${ids.reference}','retained','ACTIVE','${owner}'); update workspace_subscriptions set current_period_end=now(),cancel_at=now() where id='${uuid(state.subscriptionId)}'`);
async function waitForBasic(){for(let n=0;n<20;n++){await new Promise(r=>setTimeout(r,500));const rows=sql(`select count(*) from workspace_subscriptions s join subscription_plans p on p.id=s.plan_id where s.workspace_id='${w.id}' and s.status='ACTIVE' and p.code='FREE'`);if(rows==='1')return;}throw new Error('Scheduled fallback did not occur without a user request');}
await waitForBasic();
assert.equal(sql(`select status from workspace_subscriptions where id='${state.subscriptionId}'`),'CANCELLED');
await request(`/projects/${p.id}`,'GET',undefined,token);
for(const [table,id] of [['research_projects',p.id],['documents',document.id],['research_reports',ids.report],['research_datasets',ids.dataset],['reference_entries',ids.reference]])assert.equal(sql(`select count(*) from ${table} where id='${id}'`),'1');
results.push({scenario:'cancellation/undo/automatic boundary/no data loss',result:'PASS',workspaceId:w.id,projectId:p.id,documentId:document.id,...ids});
paidFixture('PRO');state=await request(path+'/scheduled-change','POST',{planCode:'STUDENT',billingInterval:'MONTHLY'},token);
assert.equal(state.planCode,'PRO');assert.equal(state.scheduledChange.targetPlanCode,'STUDENT');assert.equal(state.scheduledChange.paymentRequired,true);
sql(`update workspace_subscriptions set current_period_end=now() where id='${uuid(state.subscriptionId)}'; update subscription_scheduled_changes set effective_at=now() where workspace_id='${w.id}' and status='SCHEDULED'`);
await waitForBasic();state=await request(path+'/subscription','GET',undefined,token);assert.equal(state.planCode,'FREE');assert.equal(state.scheduledChange.status,'PAYMENT_REQUIRED');
results.push({scenario:'unpaid downgrade falls back to Basic',result:'PASS',workspaceId:w.id});
const outsider=await account();await request(path+'/cancel','POST',undefined,outsider.token,404);await request(path+'/scheduled-change','GET',undefined,outsider.token,404);
results.push({scenario:'cross-workspace access blocked',result:'PASS'});
let external={result:'EXTERNAL PAYSTACK TEST CHECKOUT NOT EXECUTED'};
if(process.env.SPRINT2_EXTERNAL_CHECKOUT==='1'){
 const customer=await account('example.com');const customerPath=`/workspaces/${customer.w.id}/billing`;
 try{
  const initialized=await request(customerPath+'/initialize','POST',{planCode:'STUDENT',billingInterval:'MONTHLY'},customer.token);
  assert.match(initialized.authorizationUrl,/^https:\/\/checkout\.paystack\.(com|co)\//);
  const {chromium}=await import(process.env.PLAYWRIGHT_MODULE||'file:///D:/gnfs-simulator/node_modules/playwright/index.mjs');
  const browser=await chromium.launch({headless:true});
  try{const page=await browser.newPage();await page.goto(initialized.authorizationUrl,{waitUntil:'domcontentloaded',timeout:60000});
   await page.waitForFunction(()=>document.body.innerText.trim().length>30,{timeout:30000});
   await page.screenshot({path:'.local-acceptance/sprint2-paystack-checkout.png',fullPage:true});
   const text=await page.locator('body').innerText();
   await writeFile('.local-acceptance/sprint2-paystack-checkout.txt',text);
   external={result:'EXTERNAL PAYSTACK TEST CHECKOUT NOT EXECUTED',initialization:'PASS',reason:/Cloudflare|security verification/i.test(text)?'Hosted checkout blocked by browser security verification.':'Hosted checkout inspected; payment completion not executed.',workspaceId:customer.w.id,reference:initialized.reference,authorizationUrl:initialized.authorizationUrl};
  }finally{await browser.close();}
 }catch(error){external={result:'EXTERNAL PAYSTACK TEST CHECKOUT NOT EXECUTED',reason:error.name};}
}
const evidence={verifiedAt:new Date().toISOString(),apiBase:base,fixturePaidSetup:true,fixtureDatabase:'research_subscription_sprint2_live',results,external};
await writeFile('docs/verification/subscription-sprint2-acceptance.json',JSON.stringify(evidence,null,2));console.log(JSON.stringify(evidence,null,2));
