// Authorized historical-project reads only. Requires a backend whose DB connections are forced read-only.
import assert from 'node:assert/strict';
import {createHmac,randomUUID} from 'node:crypto';
import {execFileSync} from 'node:child_process';
import fs from 'node:fs';
const fixtures=[['6385ab0e-1a06-4cd9-9f99-c02f59af5834','f2435915-1617-4bc2-bdbd-8a3f316e2ccb'],['c6585864-4158-42cf-9b24-2c95343044db','c9a0648a-4ff2-4ca1-8d37-5008d483cfea'],['fc92cdcd-0449-43dd-b2cf-c99618d50404','c9a0648a-4ff2-4ca1-8d37-5008d483cfea']];
assert.equal(process.env.PGOPTIONS,'-c default_transaction_read_only=on');
const query=sql=>execFileSync('psql',['-X','-h','localhost','-U',process.env.POSTGRES_USER,'-d',process.env.POSTGRES_DB,'-At','-v','ON_ERROR_STOP=1','-c',sql],{encoding:'utf8'}).trim();
// The dedicated read-only loopback backend must use an explicitly supplied test signing key.
const signingKey=process.env.PHASE6_LEGACY_JWT_SECRET;
assert.ok(signingKey,'Local legacy backend JWT configuration is required');
const all=[];
for(const [project,user] of fixtures){
 const scopes={research_projects:`id='${project}'`,research_reports:`project_id='${project}'`,research_report_chapters:`report_id in(select id from research_reports where project_id='${project}')`,research_report_sections:`chapter_id in(select c.id from research_report_chapters c join research_reports r on r.id=c.report_id where r.project_id='${project}')`,documents:`project_id='${project}'`,document_versions:`document_id in(select id from documents where project_id='${project}')`,project_references:`project_id='${project}'`,reference_entries:`id in(select reference_id from project_references where project_id='${project}')`,analysis_runs:`project_id='${project}'`,analysis_results:`project_id='${project}'`};
 const fingerprint=()=>Object.entries(scopes).map(([table,where])=>({table,value:query(`select count(*)||'|'||md5(coalesce(string_agg(h,',' order by h),'')) from(select md5(to_jsonb(t)::text) h from ${table} t where ${where}) x`)}));
 const before=fingerprint();
 const now=Math.floor(Date.now()/1000),enc=v=>Buffer.from(JSON.stringify(v)).toString('base64url');
 const data=`${enc({alg:'HS256',typ:'JWT'})}.${enc({iss:'research-assistant-api',sub:user,iat:now,exp:now+900,jti:randomUUID()})}`;
 const token=`${data}.${createHmac('sha256',Buffer.from(signingKey,'base64')).update(data).digest('base64url')}`;
 const get=async path=>{const r=await fetch(`http://localhost:8108/api/v1${path}`,{headers:{Authorization:`Bearer ${token}`},signal:AbortSignal.timeout(60000)});const text=await r.text();assert.equal(r.status,200,`${path}: ${r.status} ${text.slice(0,300)}`);return JSON.parse(text)};
 const metadata=await get(`/projects/${project}`);assert.equal(metadata.id,project);
 const intelligence=await get(`/projects/${project}/project-intelligence`);assert.equal(intelligence.project.projectId,project);
 await get(`/projects/${project}/readiness`);
 const reports=await get(`/projects/${project}/reports`);for(const report of reports.content||[])await get(`/reports/${report.id}/structure`);
 const refs=await get(`/projects/${project}/references`),docs=await get(`/projects/${project}/documents`),analysis=await get(`/projects/${project}/analysis-runs`);
 const after=fingerprint();assert.deepEqual(after,before,'Legacy source rows must remain byte-for-byte equivalent');
 all.push({projectId:project,createdAt:metadata.createdAt,reportCount:reports.totalElements,referenceCount:refs.totalElements,documentCount:docs.totalElements,legacyAnalysisCount:analysis.totalElements??analysis.length,legacyFactCount:intelligence.legacyFacts.length,scopedPreservation:before.map(({table,value})=>({table,count:Number(value.split('|')[0]),hash:value.split('|')[1]})),unchanged:true});
}
fs.mkdirSync('.local-acceptance',{recursive:true});fs.writeFileSync('.local-acceptance/phase6-legacy.json',JSON.stringify(all,null,2));
console.log(JSON.stringify(all.map(({scopedPreservation,...summary})=>summary),null,2));
console.log('ACTUAL OCTOBER LEGACY PROJECT READ/PRESERVATION ACCEPTANCE PASSED; no source project was modified.');
