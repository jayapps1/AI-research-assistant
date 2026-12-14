import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
const base=process.env.SPRINT1_API_BASE||'http://127.0.0.1:8191/api/v1';
const results=[];
async function req(path,method='GET',body,token,status){
 const multipart=body instanceof FormData;
 const r=await fetch(base+path,{method,signal:AbortSignal.timeout(60000),headers:{...(!multipart?{'Content-Type':'application/json'}:{}),...(token?{Authorization:`Bearer ${token}`}:{})},body:body==null?undefined:multipart?body:JSON.stringify(body)});
 const raw=await r.text();assert.ok(raw,`${method} ${path}: empty response ${r.status}`);const data=JSON.parse(raw);assert.equal(r.status,status??(method==='POST'?200:200),`${method} ${path}: ${r.status} ${JSON.stringify(data)}`);return data;
}
async function account(){
 const credentials={email:`sprint1-${crypto.randomUUID()}@example.test`,password:`Test@${crypto.randomUUID()}7`};
 await req('/auth/register','POST',{...credentials,firstName:'Sprint1',lastName:'Disposable',locale:'en'},null,201);
 const login=await req('/auth/login','POST',credentials);
 const token=login.accessToken;
 const w=await req('/workspaces/personal/ensure','POST',null,token);
 return {token,w,userId:JSON.parse(Buffer.from(token.split('.')[1],'base64url')).sub};
}
const admin=await account();
assert.match(admin.userId,/^[0-9a-f-]{36}$/);
execFileSync('C:/Program Files/PostgreSQL/18/bin/psql.exe',['-h','localhost','-d','research_assist','-w','-v','ON_ERROR_STOP=1','-c',`insert into subscription_sprint1.system_user_roles(id,user_id,role) values(gen_random_uuid(),'${admin.userId}','SYSTEM_ADMIN')`],{stdio:'pipe'});
for(const [code,name,projects,sources,gb,credits] of [['FREE','Basic',1,5,2,50],['STUDENT','Student Companion',5,20,10,650],['PRO','Platinum Researcher',25,null,50,2500]]){
 const {token,w}=await account();
 if(code!=='FREE')await req('/admin/complimentary-access','POST',{workspaceId:w.id,planCode:code,type:'TESTER_ACCESS',reason:'Disposable Sprint 1 acceptance',expiresAt:new Date(Date.now()+86400000).toISOString()},admin.token);
 const sub=await req(`/workspaces/${w.id}/billing/subscription`,'GET',null,token);assert.equal(sub.planName,name);
 const ents=await req(`/workspaces/${w.id}/entitlements`,'GET',null,token);const entitlement=f=>ents.find(e=>e.feature===f);
 for(const [f,value] of [['PROJECT_CREATION',projects],['DOCUMENT_COUNT',sources],['STORAGE',gb*1024**3],['AI_GENERATION_CREDITS_MONTHLY',credits]])assert.equal(entitlement(f).limit,value);
 assert.equal(entitlement('REPORT_EXPORT_PDF').enabled,code!=='FREE');assert.equal(entitlement('ADVANCED_STATISTICS').enabled,code!=='FREE');
 if(code==='PRO')assert.equal(entitlement('PRIORITY_SUPPORT').enabled,true);
 const initial=await req(`/workspaces/${w.id}/usage`,'GET',null,token);assert.equal(initial.projects.used,0);assert.equal(initial.sources.used,0);assert.equal(initial.storage.used,0);
 let first;
 for(let n=0;n<projects;n++){const p=await req(`/workspaces/${w.id}/projects`,'POST',{title:`Sprint 1 disposable ${n}`,workspaceType:'ACADEMIC_RESEARCH'},token,201);first??=p;}
 const projectError=await req(`/workspaces/${w.id}/projects`,'POST',{title:'Blocked project'},token,429);assert.equal(projectError.validationErrors.scope,'CAPACITY');
 async function upload(path){const form=new FormData();form.append('file',new Blob(['Small valid research source.'],{type:'text/plain'}),'source.txt');return req(path,'POST',form,token,201);}
 const docs=[];for(let n=0;n<(sources??26);n++)docs.push(await upload(`/projects/${first.id}/documents`));
 if(sources!==null){const form=new FormData();form.append('file',new Blob(['Sixth source.'],{type:'text/plain'}),'extra.txt');const error=await req(`/projects/${first.id}/documents`,'POST',form,token,429);assert.equal(error.validationErrors.scope,'CAPACITY');assert.ok(!('resetAt' in error.validationErrors));}
 await upload(`/documents/${docs.at(-1).id}/versions`);
 await req(`/documents/${docs[0].id}/archive`,'POST',null,token);
 await upload(`/projects/${first.id}/documents`);
 if(code==='FREE') {
  const planList=await req('/admin/subscription-plans','GET',null,admin.token);
  const plan=(Array.isArray(planList)?planList:planList.content).find(p=>p.code==='FREE');
  const update=limit=>req(`/admin/subscription-plans/${plan.id}/entitlements`,'PUT',{entitlements:[{feature:'DOCUMENT_COUNT',enabled:true,limitMode:'LIMITED',limitValue:limit,limitUnit:'DOCUMENTS'}]},admin.token);
  try {await update(6);await upload(`/projects/${first.id}/documents`);} finally {await update(5);}
  const over=await req(`/workspaces/${w.id}/usage`,'GET',null,token);assert.equal(over.sources.used,6);assert.equal(over.sources.limit,5);
  await req(`/documents/${docs[1].id}/archive`,'POST',null,token);
 }
 await req(`/projects/${first.id}/archive`,'POST',null,token);
 await req(`/workspaces/${w.id}/projects`,'POST',{title:'Archive freed a project slot'},token,201);
 const final=await req(`/workspaces/${w.id}/usage`,'GET',null,token);assert.equal(final.sources.used,sources??26);
 results.push({code,name,workspaceId:w.id,projects:final.projects,sources:final.sources,storage:final.storage,credits,result:'PASS'});
 console.log(JSON.stringify(results.at(-1)));
}
console.log('PASS: live Basic, Student Companion and Platinum Researcher; complimentary TESTER_ACCESS only; no payments created.');
