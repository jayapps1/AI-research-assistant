// Disposable loopback acceptance. Existing IntelliJ TEST credentials belong to the running
// backend process only; this script never reads, prints or persists payment credentials.
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { writeFile } from 'node:fs/promises';
const {chromium}=await import(process.env.PLAYWRIGHT_MODULE||'file:///D:/gnfs-simulator/node_modules/playwright/index.mjs');
const base='http://127.0.0.1:8194/api/v1';
const web=process.env.SPRINT4_WEB_BASE||'http://localhost:5173';
assert.ok(['localhost','127.0.0.1'].includes(new URL(web).hostname));
const results=[];const external=[];
const sql=query=>execFileSync('C:/Program Files/PostgreSQL/18/bin/psql.exe',['-X','-h','127.0.0.1','-p','5546','-U','phase6','-d','research_subscription_sprint4_live','-w','-At','-v','ON_ERROR_STOP=1','-c',query],{encoding:'utf8',stdio:['ignore','pipe','pipe']}).trim();
async function api(path,method='GET',body,token,expected=200){
 const response=await fetch(base+path,{method,headers:{'Content-Type':'application/json',...(token?{Authorization:`Bearer ${token}`}:{})},body:body===undefined?undefined:JSON.stringify(body),signal:AbortSignal.timeout(60000)});
 let data={};try{data=await response.json();}catch{}
 assert.equal(response.status,expected,`${method} ${path}: ${response.status} (${data.errorCode||data.code||'unknown'})`);return data;
}
async function account(){const email=`sprint4-${crypto.randomUUID()}@example.com`,password=`Disposable@${crypto.randomUUID()}7`;await api('/auth/register','POST',{email,password,firstName:'Sprint4',lastName:'Scholar',locale:'en'},undefined,201);const login=await api('/auth/login','POST',{email,password});const workspace=await api('/workspaces/personal/ensure','POST',undefined,login.accessToken);return {login,workspace};}
const admin=await account();const adminId=JSON.parse(Buffer.from(admin.login.accessToken.split('.')[1],'base64url')).sub;assert.match(adminId,/^[a-f0-9-]{36}$/i);sql(`insert into system_user_roles(id,user_id,role) values(gen_random_uuid(),'${adminId}','SYSTEM_ADMIN')`);
const customer=await account();const token=customer.login.accessToken;const workspace=customer.workspace;const wsPath=`/workspaces/${workspace.id}`;
let subscription=await api(wsPath+'/billing/subscription','GET',undefined,token);assert.equal(subscription.paymentEnvironment,'TEST');assert.equal(subscription.canManageBilling,true);
const plans=await api('/admin/subscription-plans','GET',undefined,admin.login.accessToken);const student=(Array.isArray(plans)?plans:plans.content).find(p=>p.code==='STUDENT');assert.ok(student);
const code=`SPRINT4_${crypto.randomUUID().replaceAll('-','').slice(0,10).toUpperCase()}`;
await api('/admin/billing/promotions','POST',{code,name:'Disposable Sprint 4 offer',promotionType:'PERCENTAGE_DISCOUNT',purchaseType:'SUBSCRIPTION',status:'ACTIVE',startsAt:new Date(Date.now()-60000).toISOString(),endsAt:new Date(Date.now()+86400000).toISOString(),stackable:false,percentageValue:20,currency:'GHS',applicablePlanIds:[student.id],applicableBillingIntervals:['MONTHLY'],maxRedemptions:2,maxRedemptionsPerWorkspace:1},admin.login.accessToken);
const pack=await api('/admin/billing/ai-credit-packs','POST',{code:'PACK_'+crypto.randomUUID().replaceAll('-','').slice(0,10),name:'Sprint 4 TEST top-up '+code,description:'Disposable acceptance pack',creditAmount:500,priceAmount:20,currency:'GHS',active:true,displayOrder:999},admin.login.accessToken);
const browser=await chromium.launch({headless:true});
try{
 const context=await browser.newContext({viewport:{width:390,height:844}});
 await context.addInitScript(({login,workspace})=>{sessionStorage.setItem('raa.accessToken',login.accessToken);sessionStorage.setItem('raa.refreshToken',login.refreshToken);sessionStorage.setItem('raa.user',JSON.stringify(login.user));sessionStorage.setItem('raa.workspaceId',workspace.id);},{login:customer.login,workspace});
 await context.route('**/api/v1/**',async route=>{const url=new URL(route.request().url());url.hostname='127.0.0.1';url.port='8194';const response=await route.fetch({url:url.href});await route.fulfill({response});});
 const page=await context.newPage();
 await page.goto(web+'/app/billing');await page.getByRole('heading',{name:'Basic',exact:true}).first().waitFor();
 results.push({scenario:'real Basic subscription, capacity and credit APIs rendered',result:'PASS'});
 await page.getByLabel('Code',{exact:true}).fill(code);await page.getByLabel('Promotion target',{exact:true}).selectOption('STUDENT');await page.getByRole('button',{name:'Validate promotion',exact:true}).click();await page.getByText('GHS 40.00',{exact:true}).waitFor();
 results.push({scenario:'real server-authoritative GHS 50 base, GHS 10 discount, GHS 40 payable rendered',result:'PASS'});
 for(const scenario of ['subscription','credit top-up']){
  if(scenario==='subscription')await page.getByRole('button',{name:'Upgrade to Student Companion',exact:true}).click();else await page.locator('article').filter({has:page.getByRole('heading',{name:pack.name,exact:true})}).getByRole('button',{name:'Buy for GHS 20.00',exact:true}).click();
  const responsePromise=page.waitForResponse(r=>r.request().method()==='POST'&&r.url().endsWith(scenario==='subscription'?'/billing/initialize':'/billing/ai-credits/purchase'),{timeout:60000});
  await page.getByRole('button',{name:'Continue to Paystack',exact:true}).click();const response=await responsePromise;assert.equal(response.status(),200);const initialized=await response.json();
  assert.match(initialized.authorizationUrl,/^https:\/\/checkout\.paystack\.(com|co)\//);
  const checkout=page.getByRole('link',{name:'Open Paystack Checkout',exact:true});await checkout.waitFor();
  const popupPromise=page.waitForEvent('popup');await checkout.click();const popup=await popupPromise;
  let hosted='CHECKOUT OPENED; PAYMENT NOT COMPLETED';
  try{await popup.waitForLoadState('domcontentloaded',{timeout:45000});await popup.waitForTimeout(4000);const body=await popup.locator('body').innerText();if(/security|verify you are human|verification|checking your browser|just a moment|challenge/i.test(body))hosted='HOSTED SECURITY VERIFICATION CHALLENGE';await popup.screenshot({path:`.local-acceptance/sprint4-paystack-${scenario.replaceAll(' ','-')}.png`,fullPage:true});}catch{hosted='HOSTED CHECKOUT INTERACTION UNAVAILABLE';}
  await popup.close();
  const reference=initialized.reference??initialized.internalReference;assert.ok(reference);
  const verified=await api('/billing/payment-attempts/by-reference/'+encodeURIComponent(reference),'GET',undefined,token);
  assert.notEqual(verified.status,'SUCCESS','This script does not complete external payment');
  const balance=await api(wsPath+'/ai-credits','GET',undefined,token);assert.equal(balance.purchased.remaining,0);
  subscription=await api(wsPath+'/billing/subscription','GET',undefined,token);assert.equal(subscription.effectivePlanCode,'FREE');
  external.push({scenario,initialization:'PASS',environment:'TEST',hosted,result:'EXTERNAL PAYSTACK TEST CHECKOUT NOT COMPLETED',trustedStatus:verified.status,providerStatus:verified.providerStatus,creditsGranted:0,paidActivation:false});
  await page.goto(web+'/app/billing/payment-result?reference='+encodeURIComponent(reference));await page.getByRole('heading',{name:'Payment Unsuccessful',exact:true}).waitFor();
  await page.getByRole('button',{name:'Return to Billing',exact:true}).click();await page.getByRole('heading',{name:'Basic',exact:true}).first().waitFor();
 }
 const payments=await api(wsPath+'/billing/payments','GET',undefined,token);assert.equal(payments.content.length,2);assert.ok(payments.content.every(p=>p.environment==='TEST'));assert.ok(payments.content.some(p=>p.purchaseType==='AI_CREDIT_PACK'));assert.ok(payments.content.some(p=>p.purchaseType==='SUBSCRIPTION'&&p.finalAmount===40&&p.discountAmount===10));
 results.push({scenario:'real subscription and top-up history renders failed TEST outcomes without credit grants or activation',result:'PASS'});
 await page.screenshot({path:'docs/verification/sprint4-live-billing-390.png',fullPage:true});
 await writeFile('docs/verification/subscription-sprint4-live-acceptance.json',JSON.stringify({verifiedAt:new Date().toISOString(),database:'research_subscription_sprint4_live',results,external,successfulProviderPayments:0,secretsReadByFrontend:false},null,2));
 console.log(JSON.stringify({result:'PASS',scenarios:results.length,externalCompleted:false,successfulProviderPayments:0}));
}finally{await browser.close();}
