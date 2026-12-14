// Intercepted UI fixtures verify layout and keyboard behavior; they are not provider settlements.
import assert from 'node:assert/strict';
import { mkdir, writeFile } from 'node:fs/promises';
const { chromium } = await import('file:///D:/gnfs-simulator/node_modules/playwright/index.mjs');
const base = 'http://localhost:5173';
const viewports = [[360,800],[390,844],[430,932],[768,1024],[1024,768],[1366,768],[1440,900],[1920,1080]];
const pageOf = content => ({content,size:15,totalElements:content.length,totalPages:1,number:0});
const stamp = '2026-12-13T12:00:00Z';
const plans = [['FREE','Basic',0],['STUDENT','Student Companion',50],['PRO','Platinum Researcher',150]].map(([code,name,price])=>({id:code,code,name,price,monthlyPrice:price,annualPrice:price*10,currency:'GHS',status:'ACTIVE',billingInterval:code==='FREE'?'NONE':'MONTHLY',publiclyAvailable:true,featured:code==='STUDENT',displayOrder:1,workspacesSubscribed:12,description:'Research capacity and included AI',createdAt:stamp,updatedAt:stamp}));
const credits = {included:{limit:650,used:418,remaining:232,reserved:0,resetAt:'2027-01-13T00:00:00Z'},purchased:{remaining:900},promotional:{remaining:100},totalAvailable:1232};
const subscription = {workspaceId:'workspace',workspaceName:'Sprint Acceptance Workspace',ownerEmail:'scholar@example.test',ownerName:'Research Scholar',effectivePlan:'PRO',effectivePlanName:'Platinum Researcher',storedPlan:'STUDENT',storedPlanName:'Student Companion',billingInterval:'MONTHLY',status:'ACTIVE',accessSource:'TESTER_ACCESS',periodStart:stamp,periodEnd:'2027-01-13T00:00:00Z',scheduledChangeId:'change',targetPlan:'Basic',changeEffectiveAt:'2027-01-13T00:00:00Z',changeType:'DOWNGRADE',canCancel:true,canUndoCancellation:false,canCancelScheduledChange:true,usage:{projects:{used:3,limit:5},sources:{used:13,limit:20},storage:{used:4.2*1024**3,limit:10*1024**3}},credits,history:[],payments:[],promotions:[],grants:[]};
const payment = {id:'payment',workspaceName:subscription.workspaceName,userEmail:'scholar@example.test',purchaseType:'AI_CREDIT_PACK',planName:'Quick Top-Up',baseAmount:20,discountAmount:0,amount:20,currency:'GHS',environment:'TEST',intentStatus:'FAILED',attemptCount:1,latestAttemptStatus:'FAILED',latestProviderReference:'RA-TEST-LONG-REFERENCE-123456789012345678901234567890',createdAt:stamp,attempts:[{attemptNumber:1,environment:'TEST',status:'FAILED',failureMessageSafe:'Payment was not completed.'}],activationHistory:[],creditPurchase:[]};
const campaign = {id:'campaign',code:'BACK2SCHOOL27',name:'Back to School',promotionType:'PERCENTAGE_DISCOUNT',purchaseType:'SUBSCRIPTION',status:'ACTIVE',percentageValue:20,startsAt:stamp,endsAt:'2027-02-01T00:00:00Z',redemptions:2,maxRedemptions:100,currency:'GHS',applicablePlans:'Student Companion',billingIntervals:'MONTHLY',applicablePlanIds:['STUDENT'],applicableBillingIntervals:['MONTHLY'],createdByEmail:'admin@example.test'};
const grant = {id:'grant',workspaceId:'workspace',workspaceName:subscription.workspaceName,scope:'WORKSPACE',planName:'Platinum Researcher',type:'TESTER_ACCESS',status:'ACTIVE',reason:'Acceptance verification',startsAt:stamp,expiresAt:'2027-01-13T00:00:00Z',grantedByEmail:'admin@example.test'};
const report = {environment:'TEST',asOf:stamp,range:{from:'2026-12-01T00:00:00Z',to:'2027-01-01T00:00:00Z'},current:{registeredWorkspaces:4,basicWorkspaces:1,paidStudent:1,paidPlatinum:1,activePaid:2,monthlyPaid:2,annualPaid:0,expiringSoon:1,cancellationScheduled:1,scheduledDowngrades:1,expiredCurrent:0,pastDue:0,complimentary:1,promotional:0,sponsored:0,trialing:0,testerAccess:1,developerAccess:0,averageActiveProjects:3,averageSources:13},activePromotions:1,expiredSubscriptionRecords:1,paymentFailureCount:1,paymentVolume:[{environment:'TEST',currency:'GHS',purchaseType:'SUBSCRIPTION',payments:1,amount:50,discountGiven:10,creditsPurchased:0}],creditPurchases:[{environment:'TEST',currency:'GHS',purchases:1,credits:500}],dailyVolume:[{reportDate:'2026-12-13',environment:'TEST',currency:'GHS',purchaseType:'SUBSCRIPTION',amount:50,payments:1}],planDistribution:[{code:'PRO',name:'Platinum Researcher',workspaces:2,complimentary:1}],paidPlanDistribution:[{code:'PRO',subscriptions:1}],lifecycleEvents:[{event:'RENEWED',events:1}],conversionEvents:[],aiTotals:[{bucket:'INCLUDED',type:'CONSUMPTION',credits:418}],aiConsumption:[{bucket:'INCLUDED',type:'CONSUMPTION',category:'COPILOT',credits:84}],providerCostEstimates:[],storageDistribution:[{band:'0–2 GB',workspaces:1,bytes:100}],promotionActivity:[],paymentFailures:[{environment:'TEST',status:'FAILED',attempts:1}],financialNotes:['TEST transaction volume is not real business revenue.','Only verified, settled successful payments are counted.']};
const routes = [
 ['/admin/billing','Billing Overview'],['/admin/plans','Subscription Plans'],['/admin/subscriptions','Subscriptions & Access'],['/admin/promotions','Promotions'],['/admin/payments','Payments'],['/admin/ai-credits','AI Credits'],['/admin/complimentary-access','Complimentary Access'],['/admin/billing/analytics','Commercial Analytics']
];
await mkdir('docs/verification',{recursive:true}); await mkdir('.local-acceptance',{recursive:true});
const browser=await chromium.launch({headless:true}); const errors=[]; const results=[]; let page;
try {
 const context=await browser.newContext();
 await context.addInitScript(()=>{sessionStorage.setItem('raa.accessToken','sprint5-layout-fixture');sessionStorage.setItem('raa.refreshToken','sprint5-layout-fixture');sessionStorage.setItem('raa.user',JSON.stringify({id:'admin',email:'admin@example.test',firstName:'System',lastName:'Administrator',roles:['SYSTEM_ADMIN'],systemRoles:['SYSTEM_ADMIN']}));});
 await context.route('**/api/v1/**',async route=>{
  const path=new URL(route.request().url()).pathname.split('/api/v1')[1]; let body={};
  if(path==='/admin/billing/configuration')body={environment:'TEST',asOf:stamp};
  else if(path==='/admin/billing/overview'||path==='/admin/billing/analytics')body=report;
  else if(path==='/admin/subscription-plans')body=plans;
  else if(path.endsWith('/entitlements'))body=[{featureCode:'STORAGE_BYTES',availability:'AVAILABLE',limitMode:'LIMITED',limitValue:10*1024**3}];
  else if(path==='/admin/billing/subscriptions')body=pageOf([subscription]);
  else if(path==='/admin/billing/subscriptions/workspace')body=subscription;
  else if(path==='/admin/billing/promotions/search')body=pageOf([campaign]);
  else if(path==='/admin/billing/promotions/campaign/impact')body={collected:[{environment:'TEST',currency:'GHS',payments:1,grossBase:50,discountGiven:10,collected:40}],redemptions:pageOf([]),checkoutOutcomes:[],paymentIntents:[]};
  else if(path==='/admin/billing/promotions/campaign')body=campaign;
  else if(path==='/admin/payments'||path==='/admin/payments/legacy')body=pageOf([payment]);
  else if(path==='/admin/payments/payment')body=payment;
  else if(path==='/admin/billing/ai-credit-packs')body=[{id:'pack',code:'QUICK500',name:'Quick Top-Up',credits:500,price:20,currency:'GHS',active:true,displayOrder:1}];
  else if(path==='/admin/billing/workspaces/workspace/credits')body={workspaceName:subscription.workspaceName,subscription,balance:credits,usage:{totalUsed:418,byCategory:{COPILOT:84}},ledger:pageOf([{id:'ledger',type:'ADMIN_GRANT',bucket:'PROMOTIONAL',creditAmount:100,balanceBefore:0,balanceAfter:100,sourceType:'ADMIN_GRANT',createdAt:stamp}])};
  else if(path==='/admin/billing/grants'||path==='/admin/complimentary-access')body=pageOf([grant]);
  else if(path==='/public/site')body={siteName:'Skilite Scholar'};
  else if(path==='/public/pages'||path==='/workspaces')body=[];
  else if(path.endsWith('/unread-count'))body={count:0};
  await route.fulfill({status:200,contentType:'application/json',body:JSON.stringify(body)});
 });
 page=await context.newPage();page.on('pageerror',e=>errors.push(e.message));
 async function layout(label) {
  const data=await page.evaluate(()=>({width:innerWidth,document:document.documentElement.scrollWidth,body:document.body.scrollWidth,main:[...document.querySelectorAll('main,.main')].map(e=>({width:e.clientWidth,scroll:e.scrollWidth})),outsideButtons:[...document.querySelectorAll('.topbar button')].filter(e=>{const r=e.getBoundingClientRect();return r.width>0&&(r.left<0||r.right>innerWidth+1);}).length}));
  assert.ok(data.document<=data.width+1,`${label}: document overflow ${JSON.stringify(data)}`);assert.ok(data.main.every(m=>m.scroll<=m.width+1),`${label}: main overflow ${JSON.stringify(data)}`);assert.equal(data.outsideButtons,0,`${label}: header action clipped`);return data;
 }
 async function modal(button, action) {
  await page.getByRole('button',{name:button,exact:true}).first().click();const dialog=page.getByRole('dialog');await dialog.waitFor();
  const primary=dialog.getByRole('button',{name:action,exact:true});await primary.scrollIntoViewIfNeeded();const box=await primary.boundingBox();assert.ok(box&&box.y>=0&&box.y+box.height<=page.viewportSize().height+1,`${button}: modal action inaccessible`);
  if(page.viewportSize().width===360)await page.screenshot({path:`docs/verification/sprint5-dialog-${button.toLowerCase().replaceAll(' ','-')}-360.png`});await primary.focus();await page.keyboard.press('Tab');assert.ok(await dialog.evaluate(e=>e.contains(document.activeElement)),`${button}: focus escaped`);await layout(button);await page.keyboard.press('Escape');await dialog.waitFor({state:'hidden'});
 }
 for(const [width,height] of viewports){
  await page.setViewportSize({width,height});const screens=[];
  for(const [path,heading] of routes){
   await page.goto(base+path);await page.getByRole('heading',{name:heading,exact:true}).first().waitFor();await page.getByText(/Loading billing information/).waitFor({state:'hidden'});await page.waitForTimeout(200);
   screens.push({path,...await layout(`${path} ${width}`)});
   if(path==='/admin/promotions'){await modal('Create Promotion','Confirm');await page.getByRole('button',{name:'View Campaign',exact:true}).click();await modal('PAUSED','Confirm');}
   if(path==='/admin/complimentary-access')await modal('Grant Complimentary Access','Confirm');
   if(path==='/admin/ai-credits'){await page.getByRole('button',{name:'Inspect Credits',exact:true}).click();await page.getByRole('button',{name:'Grant AI Credits',exact:true}).waitFor();await modal('Grant AI Credits','Confirm');await modal('Create Credit Pack','Confirm');}
   if(path==='/admin/plans')await modal('Entitlements','Save Entitlements');
   if(path==='/admin/subscriptions'){await page.getByRole('button',{name:'View Details',exact:true}).first().click();await page.getByRole('dialog').waitFor();await layout('Subscription detail');await page.keyboard.press('Escape');}
   if([360,768,1440].includes(width)){await page.locator('.admin-main').evaluate(e=>{e.scrollTop=0;});await page.locator('.commercial-table, .commercial-plans div').evaluateAll(nodes=>nodes.forEach(e=>{e.scrollLeft=0;}));await page.screenshot({path:`docs/verification/sprint5-${path.split('/').at(-1)}-${width}.png`,fullPage:true});}
  }
  results.push({width,height,result:'PASS',screens,modalFocus:'PASS'});
 }
 assert.deepEqual(errors,[],'Uncaught browser errors');await writeFile('docs/verification/subscription-sprint5-responsive.json',JSON.stringify({verifiedAt:new Date().toISOString(),mode:'Intercepted API fixtures; not financial acceptance',results,modalTypes:['promotion','pause confirmation','complimentary grant','AI grant','credit pack','entitlements','subscription detail'],uncaughtErrors:errors},null,2));console.log(JSON.stringify({result:'PASS',viewports:results.length,screensPerViewport:routes.length,modalTypes:7,uncaughtErrors:errors.length}));
} catch(error){if(page){await page.screenshot({path:'.local-acceptance/sprint5-browser-failure.png',fullPage:true});console.log((await page.locator('body').innerText()).slice(0,6500));console.log({errors});}throw error;}finally{await browser.close();}
