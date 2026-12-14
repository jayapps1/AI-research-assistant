import assert from 'node:assert/strict';
import fs from 'node:fs';
import {execFileSync} from 'node:child_process';
const base='http://localhost:8106/api/v1';
let token;const matrix=[];
const sql=query=>execFileSync('psql',['-X','-h','127.0.0.1','-p','5546','-U','phase6','-d','research_assistant_phase6_test','-v','ON_ERROR_STOP=1','-c',query],{stdio:'pipe'});
async function call(path,method='GET',body,deny=false,label=path){
 const form=body instanceof FormData;const r=await fetch(base+path,{method,signal:AbortSignal.timeout(90000),headers:{...(token?{Authorization:`Bearer ${token}`} :{}),...(!form?{'Content-Type':'application/json'}:{})},body:body==null?undefined:form?body:JSON.stringify(body)});
 const raw=await r.text();let data;try{data=JSON.parse(raw)}catch{data=raw}
 if(deny){matrix.push({label,method,path,status:r.status,pass:[400,403,404].includes(r.status)});return data;}
 assert.ok(r.ok,`${method} ${path} ${r.status} ${raw.slice(0,500)}`);return data;
}
async function user(){token=undefined;const credentials={email:`isolation-${crypto.randomUUID()}@example.test`,password:`Accept@${crypto.randomUUID()}7`};await call('/auth/register','POST',{...credentials,firstName:'Isolation',lastName:'Disposable',locale:'en'});const login=await call('/auth/login','POST',credentials);token=login.accessToken;return {token,id:login.user.id,ws:await call('/workspaces/personal/ensure','POST')};}
const requirement={type:'FUNCTIONAL',priority:'HIGH',title:'Retain project-owned observations',description:'A result must retain the authorized project identity.',status:'CONFIRMED',required:true,linkedObjectiveIds:[]};
const work={kind:'TEST_CASE',title:'Ownership case',status:'PASSED',required:true,testType:'SECURITY',expectedResult:'Foreign IDs are rejected',actualResult:'This fixture supplies test records; the runner separately observes rejection results.',evidenceIds:[]};
async function fixture(label){
 const u=await user();const p=await call(`/workspaces/${u.ws.id}/projects`,'POST',{title:`Phase 6 isolation ${label}`,workspaceType:'ACADEMIC_PROJECT',projectType:'SOFTWARE_SYSTEM_DEVELOPMENT'});const root=`/projects/${p.id}`;
 await call(`${root}/research-design`,'PUT',{problemStatement:`Project ${label} private fixture`,objectives:['Verify project ownership'],questions:[],hypotheses:[]});const objective=(await call(`${root}/project-intelligence`)).objectives[0];
 const req=await call(`${root}/work/requirements`,'POST',{...requirement,linkedObjectiveIds:[objective.id]});const record=await call(`${root}/work/records`,'POST',{...work,linkedRequirementId:req.id,linkedObjectiveId:objective.id});
 const report=await call(`${root}/reports/ensure`,'POST');const structure=await call(`/reports/${report.id}/structure`);const chapter=structure.chapters[0],section=chapter.sections[0];
 await call(`/report-sections/${section.id}`,'PATCH',{content:`Project ${label} isolated report source. This synthetic report is for authorization tests only.`});
 const evidence=await call(`${root}/evidence/structured`,'POST',{evidenceType:'USER_NOTE',caption:`Private ${label} note`,description:`Private ${label} observation`,sectionId:section.id});
 const image=new FormData();image.set('file',new Blob([`<svg xmlns="http://www.w3.org/2000/svg" width="200" height="80"><text x="5" y="40">Private ${label} diagram</text></svg>`],{type:'image/svg+xml'}),'private.svg');image.set('evidenceType','DIAGRAM');image.set('caption',`Private ${label} diagram`);const figure=await call(`${root}/evidence/upload`,'POST',image);
 const file=new FormData();file.set('file',new Blob(['score\n1\n2\n3\n'],{type:'text/csv'}),'isolation.csv');const imp=await call(`${root}/datasets/import`,'POST',file);await call(`/dataset-imports/${imp.importJobId}/confirm`,'POST',{mappings:[{sourceColumn:'score',proposedVariableName:'score',targetType:'DECIMAL',measurementLevel:'RATIO',ignored:false}]});await call(`/datasets/${imp.datasetId}/validate`,'POST');const variable=(await call(`/datasets/${imp.datasetId}/variables`))[0];
 const run=await call(`${root}/analysis-runs`,'POST',{objectiveId:objective.id,datasetId:imp.datasetId,title:`Private ${label} run`,analysisType:'DESCRIPTIVE',parametersJson:JSON.stringify({variableIds:[variable.id],alpha:.05,paired:false,missingDataPolicy:'LISTWISE_DELETE'})});const result=await call(`/analysis-runs/${run.id}/execute`,'POST');
 const finding=await call(`${root}/findings`,'POST',{objectiveId:objective.id,analysisResultIds:[result.id],type:'OTHER',title:`Private ${label} finding`,findingText:'The synthetic mean is 2.',origin:'USER'});
 await call(`/findings/${finding.id}/approve`,'POST');
 const discussion=await call(`/findings/${finding.id}/discussion`,'POST',{title:'Bounded interpretation',discussionText:'This is a controlled synthetic sequence, without population inference.',origin:'USER'});
 await call(`/discussions/${discussion.id}/approve`,'POST');
 const conclusion=await call(`${root}/conclusions`,'POST',{type:'OVERALL',findingIds:[finding.id],title:'Bounded conclusion',conclusionText:'The fixture retains its source result.',origin:'USER'});
 await call(`/conclusions/${conclusion.id}/approve`,'POST');
 const recommendation=await call(`${root}/recommendations`,'POST',{type:'TECHNICAL',recommendationText:'Keep project ownership enforced.',findingIds:[finding.id],conclusionIds:[conclusion.id],origin:'USER'});
 const reference=await call(`${root}/references`,'POST',{type:'BOOK',title:'Statistical Methods',publicationYear:1989,publisher:'Iowa State University Press',metadataStatus:'VERIFIED',authors:[{familyName:'Snedecor',givenName:'George',role:'AUTHOR'}],origin:'USER'});
 const conversation=await call(`${root}/rag/conversations`,'POST',{title:`Private ${label} conversation`});
 const docForm=new FormData();docForm.set('file',new Blob([`Private ${label} document for project isolation.`],{type:'text/plain'}),'isolation.txt');const document=await call(`${root}/documents`,'POST',docForm);
 const trace=await call(`${root}/traceability-links`,'POST',{sourceType:'REQUIREMENT',sourceId:req.id,targetType:'TEST_CASE',targetId:record.id,relationshipType:'VERIFIED_BY'});
 const exported=await call(`/reports/${report.id}/exports`,'POST',{format:'DOCX',draft:true});
 return {...u,p,root,objective,req,record,report,chapter,section,evidence,figure,imp,variable,run,result,finding,discussion,conclusion,recommendation,reference,conversation,document,trace,exported};
}
const a=await fixture('A'),b=await fixture('B');token=a.token;
// System administrators still need explicit tenant membership for project resources.
sql(`INSERT INTO system_user_roles(id,user_id,role) VALUES('${crypto.randomUUID()}','${a.id}','SYSTEM_ADMIN')`);
const reads=[
 ['project',`${b.root}`],['requirements',`${b.root}/work/requirements`],['work/tests',`${b.root}/work/records`],['evidence',`${b.root}/evidence/${b.evidence.id}`],['figure',`${b.root}/evidence/${b.figure.id}`],['figure storage',`/storage-objects/${b.figure.storageObjectId}/download`],['documents',`/documents/${b.document.id}`],
 ['dataset',`/datasets/${b.imp.datasetId}/summary`],['dataset variables',`/datasets/${b.imp.datasetId}/variables`],['dataset records',`/datasets/${b.imp.datasetId}/records`],['dataset import',`/dataset-imports/${b.imp.importJobId}/preview`],
 ['revision provenance',`/analysis-runs/${b.run.id}/revision-status`],['analysis runs',`${b.root}/analysis-runs`],['analysis results',`/analysis-runs/${b.run.id}/results`],['finding',`/findings/${b.finding.id}`],['discussion',`/findings/${b.finding.id}/discussion`],['discussion evidence',`/discussions/${b.discussion.id}/evidence`],['conclusion',`/conclusions/${b.conclusion.id}`],['recommendation',`/recommendations/${b.recommendation.id}`],
 ['traceability',`${b.root}/traceability-matrix`],['readiness',`${b.root}/readiness`],['report',`/reports/${b.report.id}`],['chapters',`/reports/${b.report.id}/chapters`],['sections',`/report-chapters/${b.chapter.id}/sections`],['section capability',`/report-sections/${b.section.id}/generation-capabilities`],['reference',`/references/${b.reference.id}`],['RAG conversation',`/rag/conversations/${b.conversation.id}`],['export job',`/report-exports/${b.exported.id}`],['export download',`/report-exports/${b.exported.id}/download`],['figure list',`${b.root}/reports/${b.report.id}/list-of-figures`],['AI usage',`${b.root}/ai-usage-summary`],['AI section context',`${b.root}/section-capabilities`]
];
for(const [label,path] of reads)await call(path,'GET',null,true,`Foreign read: ${label}`);
const writes=[
 [`${a.root}/work/requirements/${b.req.id}`,'PUT',requirement], [`${a.root}/work/records/${b.record.id}`,'PUT',work],
 [`${a.root}/work/records`,'POST',{...work,linkedRequirementId:b.req.id}], [`${a.root}/work/requirements`,'POST',{...requirement,linkedObjectiveIds:[b.objective.id]}],
 [`${a.root}/evidence/${b.evidence.id}`,'PUT',{caption:'Must not mutate'}], [`${a.root}/evidence/${b.evidence.id}`,'DELETE'],[`${a.root}/evidence/reorder`,'POST',{evidenceIds:[b.evidence.id]}],[`${a.root}/evidence/structured`,'POST',{evidenceType:'USER_NOTE',caption:'Foreign section rejected',description:'An observed check',sectionId:b.section.id}],
 [`${a.root}/analysis-runs`,'POST',{objectiveId:a.objective.id,datasetId:b.imp.datasetId,title:'Must reject foreign dataset',analysisType:'DESCRIPTIVE'}],
 [`${a.root}/statistical-recommendation/dataset`,'POST',{datasetId:b.imp.datasetId,variableIds:[b.variable.id],intent:'DESCRIBE',paired:false}],
 [`/analysis-runs/${b.run.id}/execute`,'POST'],[`${a.root}/findings`,'POST',{analysisResultIds:[b.result.id],type:'OTHER',title:'Reject foreign result',findingText:'Must reject'}],
 [`/findings/${b.finding.id}`,'PATCH',{findingText:'Must not mutate'}],[`/findings/${b.finding.id}/approve`,'POST'],[`/discussions/${b.discussion.id}`,'PATCH',{discussionText:'Must not mutate'}],[`/discussions/${b.discussion.id}/approve`,'POST'],
 [`${a.root}/conclusions`,'POST',{type:'OVERALL',findingIds:[b.finding.id],conclusionText:'Must reject foreign finding'}],[`${a.root}/recommendations`,'POST',{type:'TECHNICAL',recommendationText:'Must reject',conclusionIds:[b.conclusion.id]}],
 [`${a.root}/traceability-links`,'POST',{sourceType:'OBJECTIVE',sourceId:a.objective.id,targetType:'FINDING',targetId:b.finding.id,relationshipType:'SUPPORTED_BY'}],[`${a.root}/traceability-links/${b.trace.id}`,'DELETE'],
 [`/reports/${b.report.id}`,'PATCH',{title:'Must not mutate'}],[`/report-chapters/${b.chapter.id}`,'PATCH',{title:'Must not mutate'}],[`/report-sections/${b.section.id}`,'PATCH',{content:'Must not mutate'}],[`/reports/${b.report.id}/finalize`,'POST'],[`/reports/${b.report.id}/exports`,'POST',{format:'DOCX',draft:true}],
 [`/references/${b.reference.id}/archive`,'POST'],[`/documents/${b.document.id}/archive`,'POST'],[`/datasets/${b.imp.datasetId}/variables`,'POST',{variableName:'injected',label:'Must reject',type:'DECIMAL',measurementLevel:'RATIO',nullable:true}],
 [`/rag/conversations/${b.conversation.id}`,'PATCH',{title:'Must not mutate'}],[`/rag/conversations/${b.conversation.id}/queries`,'POST',{question:'Read foreign context',scopeType:'PROJECT_ALL_DOCUMENTS',documentIds:[],retrievalLimit:5}]
];
for(const [path,method,body] of writes)await call(path,method,body,true,`Foreign mutation: ${path}`);
await call(`${a.root}/evidence?sectionId=${b.section.id}`,'GET',null,true,'Foreign section-filter evidence leak');
await call(`${a.root}/reports/${b.report.id}/list-of-figures`,'GET',null,true,'Foreign report figure-list substitution');
await call(`${a.root}/reports/${b.report.id}/list-of-tables`,'GET',null,true,'Foreign report table-list substitution');
await call(`${a.root}/copilot/ask`,'POST',{context:{area:'ANALYSIS',analysisRunId:b.run.id},action:'ASK',question:'Explain the selected result'},true,'Copilot ask rejects foreign context before provider dispatch');
for(const selection of [{objectiveId:b.objective.id},{requirementId:b.req.id},{testCaseId:b.record.id},{evidenceIds:[b.evidence.id]},{documentIds:[b.document.id]},{datasetId:b.imp.datasetId},{analysisRunId:b.run.id},{findingId:b.finding.id},{reportId:b.report.id},{chapterId:b.chapter.id},{sectionId:b.section.id}])await call(`${a.root}/copilot/context`,'POST',{area:'REPORT',...selection},true,`Copilot foreign selector ${Object.keys(selection)[0]}`);
// Read-only/editor/workspace-admin HTTP mutation and administration boundaries.
const c=await user();sql(`INSERT INTO workspace_memberships(id,workspace_id,user_id,role,status) VALUES('${crypto.randomUUID()}','${a.ws.id}','${c.id}','MEMBER','ACTIVE'); INSERT INTO project_memberships(id,project_id,user_id,role,status) VALUES('${crypto.randomUUID()}','${a.p.id}','${c.id}','VIEWER','ACTIVE')`);
token=c.token;await call(a.root);
for(const [path,method,body] of [[`${a.root}/work/requirements`,'POST',requirement],[`${a.root}/work/records`,'POST',work],[`${a.root}/evidence/structured`,'POST',{evidenceType:'USER_NOTE',caption:'Denied viewer mutation'}],[`/report-sections/${a.section.id}`,'PATCH',{content:'Denied viewer mutation'}],[`/analysis-runs/${a.run.id}/execute`,'POST'],[`${a.root}/references`,'POST',{type:'BOOK',title:'Denied viewer mutation'}]])await call(path,method,body,true,`VIEWER mutation: ${path}`);
sql(`UPDATE project_memberships SET role='EDITOR' WHERE project_id='${a.p.id}' AND user_id='${c.id}'`);
await call(`${a.root}/work/requirements`,'POST',{...requirement,title:'Authorized editor requirement'});
await call(`/reports/${a.report.id}/finalize`,'POST',null,true,'EDITOR cannot finalize');await call(`/findings/${a.finding.id}/approve`,'POST',null,true,'EDITOR cannot approve finding');
sql(`UPDATE workspace_memberships SET role='ADMIN' WHERE workspace_id='${a.ws.id}' AND user_id='${c.id}'`);
await call(`/findings/${a.finding.id}/approve`,'POST');await call(b.root,'GET',null,true,'Workspace ADMIN cannot read unrelated workspace');
token=b.token;assert.notEqual((await call(`/reports/${b.report.id}`)).title,'Must not mutate');assert.notEqual((await call(`/documents/${b.document.id}`)).status,'ARCHIVED');
const retainedLinks=(await call(`${b.root}/traceability-matrix`)).structured.links;
assert.ok(retainedLinks.some(link=>link.id===b.trace.id),'Foreign deletion must preserve the owner\'s manual traceability link');
await call(`${b.root}/traceability-links/${b.trace.id}`,'DELETE');
assert.ok(!(await call(`${b.root}/traceability-matrix`)).structured.links.some(link=>link.id===b.trace.id),'Owner deletion must remove the manual link');
await call(`${b.root}/traceability-links/${b.trace.id}`,'DELETE',null,true,'Repeated deletion of a missing traceability link');
assert.equal(matrix.at(-1).status,404,'A missing traceability link must return 404');
assert.equal(matrix.find(check=>check.method==='DELETE'&&check.path===`${a.root}/traceability-links/${b.trace.id}`)?.status,404,'A foreign traceability link must return 404');
fs.mkdirSync('.local-acceptance/phase6-isolation',{recursive:true});fs.writeFileSync('.local-acceptance/phase6-isolation/matrix.json',JSON.stringify({projectA:a.p.id,projectB:b.p.id,workspaceA:a.ws.id,workspaceB:b.ws.id,checks:matrix},null,2));
const failed=matrix.filter(x=>!x.pass);console.log(JSON.stringify({checks:matrix.length,passed:matrix.length-failed.length,failed},null,2));assert.deepEqual(failed,[]);console.log('COMPREHENSIVE LIVE ENDPOINT/ROLE ISOLATION ACCEPTANCE PASSED');
