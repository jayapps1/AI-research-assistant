// UI fixtures only: these checks prove rendering and interactions, not external payment settlement.
import assert from 'node:assert/strict';
import { mkdir, writeFile } from 'node:fs/promises';
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE || 'file:///D:/gnfs-simulator/node_modules/playwright/index.mjs');
const base = process.env.SPRINT4_WEB_BASE || 'http://localhost:5173';
assert.ok(['127.0.0.1', 'localhost'].includes(new URL(base).hostname));
const viewports = [[360,800],[390,844],[430,932],[768,1024],[1024,768],[1366,768],[1440,900],[1920,1080]];
const planRows = [['FREE','Basic',0,0],['STUDENT','Student Companion',50,500],['PRO','Platinum Researcher',150,1500]].map(([code,name,monthlyPrice,annualPrice])=>({id:code,code,name,monthlyPrice,annualPrice,currency:'GHS',features:['Research capacity and monthly included AI','Existing research remains available'],description:'Capacity for your research workspace'}));
const workspace = {id:'sprint4-ui-workspace',name:'Academic Research Workspace',type:'PERSONAL',currentUserRole:'OWNER'};
const empty = {content:[],size:10,totalElements:0,totalPages:0};
const tomorrow = new Date(Date.now()+6*86400000).toISOString();
const periodEnd = new Date(Date.now()+30*86400000).toISOString();
const student = {planCode:'STUDENT',effectivePlanCode:'STUDENT',planName:'Student Companion',effectivePlanName:'Student Companion',paidPlanCode:'STUDENT',paidPlanName:'Student Companion',price:50,currency:'GHS',billingInterval:'MONTHLY',status:'ACTIVE',renewalMode:'MANUAL',accessSource:'PAID',periodStart:new Date().toISOString(),periodEnd,accessExpiresAt:periodEnd,canManageBilling:true,canCancel:true,canRenew:true,isPaid:true,paymentEnvironment:'TEST',planActions:[{planCode:'PRO',billingInterval:'MONTHLY',action:'UPGRADE'},{planCode:'STUDENT',billingInterval:'YEARLY',action:'SCHEDULE'},{planCode:'STUDENT',billingInterval:'MONTHLY',action:'RENEW'},{planCode:'FREE',billingInterval:'NONE',action:'SCHEDULE'}]};
let sub = {...student};
let credits = {included:{limitMode:'LIMITED',limit:650,used:418,remaining:232,resetAt:tomorrow},purchased:{remaining:900},promotional:{remaining:100},totalAvailable:1232};
let usage = {projects:{used:3,limit:5,remaining:2,growthAllowed:true,scope:'CAPACITY'},sources:{used:13,limit:20,remaining:7,growthAllowed:true,scope:'CAPACITY'},storage:{used:4.2*1024**3,limit:10*1024**3,remaining:5.8*1024**3,unit:'BYTES',scope:'CAPACITY',growthAllowed:true}};
let resultStatus = 'SUCCESS';
const results=[]; const errors=[]; const mutations=[];
await mkdir('docs/verification',{recursive:true});
const browser = await chromium.launch({headless:true});
let debugPage;
try {
 const context = await browser.newContext();
 await context.addInitScript(({workspace})=>{
  sessionStorage.setItem('raa.accessToken','sprint4-local-ui-fixture');
  sessionStorage.setItem('raa.refreshToken','sprint4-local-ui-fixture');
  sessionStorage.setItem('raa.user',JSON.stringify({id:'sprint4-ui-user',email:'fixture@example.test',firstName:'Research',lastName:'Scholar',roles:['USER'],capabilities:[]}));
  sessionStorage.setItem('raa.workspaceId',workspace.id);
 },{workspace});
 await context.route('**/api/v1/**',async route=>{
  const request=route.request(); const path=new URL(request.url()).pathname.split('/api/v1')[1];
  let body={};
  if(request.method()!=='GET')mutations.push({path,method:request.method()});
  if(path==='/workspaces')body=[workspace];
  else if(path==='/workspaces/personal/ensure')body=workspace;
  else if(path==='/public/pricing')body=planRows;
  else if(path.includes('/billing/plans/')&&path.endsWith('/breakdown'))body={planCode:'PRO',billingInterval:'MONTHLY',currency:'GHS',baseAmount:150,totalAmount:150};
  else if(path==='/public/site')body={siteName:'Skilite Scholar'};
  else if(path==='/public/pages')body=[];
  else if(path==='/dashboard')body={greeting:'Welcome back, Scholar',currentWorkspace:workspace,recentProjects:[],recentTasks:[],recentActivities:[],aiUsage:{requestsToday:0,requestsThisMonth:0},activeProjectCount:3,documentCount:13};
  else if(path.endsWith('/billing/subscription'))body=sub;
  else if(path.endsWith('/billing/cancel')){sub={...sub,canCancel:false,canUndoCancellation:true,cancellationScheduled:true,cancelAt:periodEnd};body=sub;}
  else if(path.endsWith('/billing/undo-cancellation')){sub={...sub,canCancel:true,canUndoCancellation:false,cancellationScheduled:false,cancelAt:null};body=sub;}
  else if(path.endsWith('/billing/scheduled-change')){sub={...sub,scheduledChange:{targetPlanCode:'FREE',targetPlanName:'Basic',targetBillingInterval:'NONE',effectiveAt:periodEnd,paymentRequired:false}};body=sub;}
  else if(path.endsWith('/billing/scheduled-change/cancel')){sub={...sub,scheduledChange:null};body=sub;}
  else if(path.endsWith('/billing/promotions/validate'))body={valid:true,promotionName:'Student offer',baseAmount:50,discountAmount:10,finalAmount:40,bonusCredits:0,userSafeMessage:'Eligible for this purchase.'};
  else if(path.endsWith('/billing/initialize')||path.endsWith('/billing/ai-credits/purchase'))body={authorizationUrl:'https://checkout.paystack.com/sprint4-ui-fixture',status:'INITIALIZED'};
  else if(path.endsWith('/ai-credits'))body=credits;
  else if(path.endsWith('/ai-credits/usage'))body={totalUsed:418,byCategory:{COPILOT:84,LITERATURE_SYNTHESIS:126,REPORT_DRAFTING:172,DOCUMENT_RAG:36},resetAt:tomorrow};
  else if(path.endsWith('/billing/ai-credit-packs'))body=[{id:'pack',code:'QUICK500',name:'Quick Top-Up',credits:500,price:20,currency:'GHS',active:true}];
  else if(path.endsWith('/ai-credits/ledger'))body={...empty,content:[{id:'ledger',createdAt:new Date().toISOString(),type:'CONSUMPTION',bucket:'INCLUDED',creditAmount:2,balanceAfter:232}]};
  else if(path.endsWith('/billing/payments'))body={...empty,content:[{id:'intent',name:'Student Companion',purchaseType:'SUBSCRIPTION',billingInterval:'MONTHLY',baseAmount:50,discountAmount:10,finalAmount:40,currency:'GHS',status:'PAYMENT_PENDING',attemptStatus:'PENDING',reference:'RA-SPRINT4-LONG-REFERENCE-123456789012345678901234567890',environment:'TEST',createdAt:new Date().toISOString(),promotionCode:'SAVE20'}]};
  else if(path.endsWith('/billing/transactions'))body={...empty,content:[{id:'legacy',reference:'LEGACY-VERY-LONG-PAYMENT-REFERENCE-12345678901234567890',planCode:'STUDENT',billingInterval:'MONTHLY',amount:50,currency:'GHS',status:'SUCCESS',environment:'TEST',createdAt:new Date().toISOString()}]};
  else if(path.endsWith('/usage'))body=usage;
  else if(path.includes('/billing/payment-attempts/by-reference/'))body={paymentAttemptId:'attempt',paymentIntentId:'intent',workspaceId:workspace.id,planCode:'QUICK500',planName:'Quick Top-Up',purchaseType:'AI_CREDIT_PACK',expectedAmount:20,currency:'GHS',status:resultStatus,internalReference:'RA-UI-LONG-REFERENCE-123456789012345678901234567890',retryable:false,environment:'TEST'};
  else if(path.endsWith('/notifications/unread-count'))body={count:0};
  else if(path.includes('/notifications'))body=empty;
  else if(path.endsWith('/projects')||path.endsWith('/members'))body=[];
  await route.fulfill({status:200,contentType:'application/json',body:JSON.stringify(body)});
 });
 const page=await context.newPage(); debugPage=page; page.on('pageerror',error=>errors.push(error.message));
 async function noOverflow(label) {
  const layout=await page.evaluate(()=>({viewport:innerWidth,document:document.documentElement.scrollWidth,body:document.body.scrollWidth,clipped:[...document.querySelectorAll('.billing-plan,.billing-facts dd,.billing-section-nav,.billing-confirmation,.billing-workspace progress')].filter(e=>e.scrollWidth>e.clientWidth+2).map(e=>e.className||e.tagName),headerCollision:[...document.querySelectorAll('.topbar > .brand,.topbar > .toolbar')].some(e=>{const r=e.getBoundingClientRect(),h=document.querySelector('.topbar').getBoundingClientRect();return r.top<h.top||r.bottom>h.bottom+1})}));
  assert.ok(layout.document<=layout.viewport+1,`${label}: page overflow ${JSON.stringify(layout)}`);
  const main=await page.locator('.main').evaluate(e=>({width:e.clientWidth,scrollWidth:e.scrollWidth}));
  assert.ok(main.scrollWidth<=main.width+1,`${label}: main content overflow`);
  assert.deepEqual(layout.clipped,[],`${label}: clipped content`);
  assert.equal(layout.headerCollision,false,`${label}: mobile navigation collision`);
  const outsideActions=await page.locator('.topbar button').evaluateAll(nodes=>nodes.filter(e=>{const r=e.getBoundingClientRect();return r.right>innerWidth+1||r.left<0;}).length);
  assert.equal(outsideActions,0,`${label}: clipped header action`);
  return layout;
 }
 async function modalCheck(button,confirm) {
  await page.getByRole('button',{name:button,exact:true}).click();
  const dialog=page.getByRole('dialog'); await dialog.waitFor();
  const action=dialog.getByRole('button',{name:confirm,exact:true});await action.scrollIntoViewIfNeeded();
  const box=await action.boundingBox(); assert.ok(box&&box.y>=0&&box.y+box.height<=page.viewportSize().height+1,'Modal primary action is outside viewport');
  await action.focus(); assert.equal(await action.evaluate(e=>e===document.activeElement),true);
  await page.keyboard.press('Tab');assert.equal(await dialog.evaluate(e=>e.contains(document.activeElement)),true,'Keyboard focus escaped modal');
  await page.keyboard.press('Escape');await dialog.waitFor({state:'hidden'});
 }
 for(const [width,height] of viewports){
  await page.setViewportSize({width,height});
  await page.goto(base+'/app/billing');await page.getByRole('heading',{name:'Student Companion',exact:true}).first().waitFor();
  await page.getByRole('button',{name:'Cancel Subscription',exact:true}).waitFor();
  await page.getByLabel('Code',{exact:true}).fill('SAVE20');await page.getByLabel('Promotion target',{exact:true}).selectOption('STUDENT');
  await page.getByRole('button',{name:'Validate promotion',exact:true}).click();await page.getByText('GHS 40.00',{exact:true}).first().waitFor();
  const billing=await noOverflow(`Billing ${width}`);
  await modalCheck('Cancel Subscription','Cancel at Period End');
  await modalCheck('Upgrade to Platinum Researcher','Continue to Paystack');
  await modalCheck('Switch to Basic at period end','Confirm scheduled change');
  await modalCheck('Buy for GHS 20.00','Continue to Paystack');
  await page.getByLabel('Use promotion for').selectOption('DIRECT');await modalCheck('Redeem access or credits','Confirm promotion');await page.getByLabel('Use promotion for').selectOption('SUBSCRIPTION');
  if([360,768,1440].includes(width)){await page.locator('.billing-workspace > header').scrollIntoViewIfNeeded();await page.screenshot({path:`docs/verification/sprint4-billing-${width}.png`,fullPage:true});}
  await page.goto(base+'/app');await page.getByRole('link',{name:'Manage Plan',exact:true}).waitFor();const dashboard=await noOverflow(`Dashboard ${width}`);
  if(width===390||width===1440)await page.screenshot({path:`docs/verification/sprint4-dashboard-${width}.png`,fullPage:true});
  await page.goto(base+'/app/billing/payment-result?reference=RA-UI');await page.getByRole('heading',{name:'Payment Successful',exact:true}).waitFor();const payment=await noOverflow(`Payment result ${width}`);
  if(width===390)await page.screenshot({path:'docs/verification/sprint4-payment-result-390.png',fullPage:true});
  const contrast=await page.locator('.payment-receipt').evaluate(e=>{
    const rgb=s=>s.match(/[\d.]+/g).slice(0,3).map(Number).map(v=>{v/=255;return v<=.04045?v/12.92:((v+.055)/1.055)**2.4;});
    const l=s=>rgb(s).reduce((v,c,i)=>v+c*[.2126,.7152,.0722][i],0);
    const style=getComputedStyle(e),a=l(style.color),b=l(style.backgroundColor);return (Math.max(a,b)+.05)/(Math.min(a,b)+.05);
  });assert.ok(contrast>=4.5,`Receipt contrast ${contrast} below 4.5`);
  results.push({width,height,result:'PASS',billing,dashboard,payment,receiptContrast:contrast,modals:['cancellation','upgrade','downgrade','top-up','promotion'],keyboardFocus:'PASS'});
 }
 for(const state of ['basic','platinum','complimentary','trial','cancelScheduled','scheduledDowngrade','overQuota','exhausted']){
  sub={...student};credits={...credits,included:{...credits.included,used:418,remaining:232},totalAvailable:1232};
  if(state==='basic'){sub={...sub,planCode:'FREE',effectivePlanCode:'FREE',planName:'Basic',effectivePlanName:'Basic',billingInterval:'NONE',accessSource:'FREE_DEFAULT',isPaid:false,canCancel:false,canRenew:false,price:0};credits={included:{limitMode:'LIMITED',limit:50,used:22,remaining:28,resetAt:tomorrow},purchased:{remaining:0},promotional:{remaining:0},totalAvailable:28};}
  if(state==='platinum'){sub={...sub,planCode:'PRO',effectivePlanCode:'PRO',planName:'Platinum Researcher',effectivePlanName:'Platinum Researcher',price:150};credits={...credits,included:{...credits.included,limit:2500,used:1842,remaining:658},totalAvailable:1658};}
  if(state==='complimentary'||state==='trial')sub={...sub,effectivePlanCode:'PRO',effectivePlanName:'Platinum Researcher',isComplimentary:true,accessSource:state==='trial'?'PROMOTIONAL':'SPONSORED',accessExpiresAt:tomorrow};
  if(state==='cancelScheduled')sub={...sub,cancellationScheduled:true,cancelAt:periodEnd,canCancel:false,canUndoCancellation:true};
  if(state==='scheduledDowngrade')sub={...sub,scheduledChange:{targetPlanName:'Student Companion',targetBillingInterval:'MONTHLY',effectiveAt:periodEnd,paymentRequired:true}};
  if(state==='overQuota')usage={...usage,storage:{...usage.storage,used:7*1024**3,limit:2*1024**3,overQuota:true,overQuotaAmount:5*1024**3,growthAllowed:false,remaining:0}};
  if(state==='exhausted')credits={...credits,included:{...credits.included,used:650,remaining:0},totalAvailable:0};
  await page.setViewportSize({width:390,height:844});await page.goto(base+'/app/billing');await page.getByRole('heading',{name:'Research capacity',exact:true}).waitFor();await page.getByText('Loading subscription information…',{exact:true}).waitFor({state:'hidden'});await noOverflow(state);
  if(state==='trial')await page.getByText(/Promotional \/ trial/).waitFor();
  await page.screenshot({path:`docs/verification/sprint4-state-${state}-390.png`,fullPage:true});
 }
 resultStatus='FAILED';await page.goto(base+'/app/billing/payment-result?reference=RA-UI');await page.getByRole('heading',{name:'Payment Unsuccessful',exact:true}).waitFor();await noOverflow('failed payment');
 resultStatus='SUCCESS';await page.goto(base+'/app/billing/payment-result?reference=RA-UI');await page.getByRole('heading',{name:'Payment Successful',exact:true}).waitFor();await page.evaluate(()=>{document.documentElement.dataset.theme='dark';});await page.screenshot({path:'docs/verification/sprint4-payment-result-dark-390.png',fullPage:true});
 assert.deepEqual(errors,[],'Uncaught browser errors');
 await writeFile('docs/verification/subscription-sprint4-responsive.json',JSON.stringify({verifiedAt:new Date().toISOString(),mode:'Intercepted API UI fixtures; not provider payment acceptance',results,states:['basic','student','platinum','complimentary','trial','cancelScheduled','scheduledDowngrade','overQuota','exhausted','paymentSuccess','paymentFailure'],uncaughtErrors:errors,mutations:mutations.length},null,2));
 console.log(JSON.stringify({result:'PASS',viewports:results.length,screensPerViewport:3,modalTypes:5,states:11,uncaughtErrors:errors.length}));
} catch(error) {
 if(debugPage){await debugPage.screenshot({path:'.local-acceptance/sprint4-browser-failure.png',fullPage:true});console.log((await debugPage.locator('body').innerText()).slice(0,7000));console.log({errors});}
 throw error;
} finally {await browser.close();}
