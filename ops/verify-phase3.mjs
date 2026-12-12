import assert from 'node:assert/strict';
const base=process.env.PHASE3_API_BASE || 'http://localhost:8103/api/v1';
let token;
async function request(path,method='GET',body,expected) {
 const response=await fetch(base+path,{method,signal:AbortSignal.timeout(60000),headers:{...(token?{Authorization:`Bearer ${token}`}:{ }),...(body instanceof FormData?{}:{'Content-Type':'application/json'})},body:body==null?undefined:body instanceof FormData?body:JSON.stringify(body)});
 const raw=await response.text();let data;try{data=JSON.parse(raw);}catch{data=raw;}
 if(expected){assert.equal(response.status,expected,`${path}: ${JSON.stringify(data)}`);return data;}
 assert.ok(response.ok,`${method} ${path}: ${response.status} ${JSON.stringify(data)}`);return data;
}
const email=`phase3-${crypto.randomUUID()}@example.test`, password=`Accept@${crypto.randomUUID()}7`;
await request('/auth/register','POST',{email,password,firstName:'Phase3',lastName:'Acceptance',locale:'en'});
const login=await request('/auth/login','POST',{email,password});token=login.accessToken;
const workspace=await request('/workspaces/personal/ensure','POST');
const create=(title,workspaceType,projectType)=>request(`/workspaces/${workspace.id}/projects`,'POST',{title,workspaceType,...(projectType?{projectType}:{})});
const research=await create('Phase 3 labelled synthetic quantitative fixture','ACADEMIC_RESEARCH');
const software=await create('Phase 3 software acceptance fixture','ACADEMIC_PROJECT','SOFTWARE_SYSTEM_DEVELOPMENT');
for(const p of [research,software])await request(`/projects/${p.id}/research-design`,'PUT',{problemStatement:'Verify objective traceability through the live API.',objectives:['Verify saved sources and objective coverage'],questions:['Can the saved source be traced?'],hypotheses:[]});
const summary=id=>request(`/projects/${id}/project-intelligence`);
const objective=(await summary(research.id)).objectives[0];const softwareObjective=(await summary(software.id)).objectives[0];
const initial=await request(`/projects/${research.id}/readiness`);const usage=await request(`/projects/${research.id}/ai-usage-summary`);
assert.equal((await request(`/projects/${research.id}/analysis-intelligence`)).objectives[0].status,'NOT_STARTED');
await request(`/projects/${research.id}/analysis-runs`,'POST',{objectiveId:objective.id,title:'Missing dataset rejected',analysisType:'DESCRIPTIVE_SUMMARY'},400);
const file=new FormData();file.set('file',new Blob(['group,response\nA,yes\nA,no\nB,yes\nB,yes\n'],{type:'text/csv'}),'phase3-labelled-synthetic-fixture.csv');
const imported=await request(`/projects/${research.id}/datasets/import`,'POST',file);
let preview;for(let n=0;n<40;n++){try{preview=await request(`/dataset-imports/${imported.importJobId}/preview`);if(preview.columns?.length)break;}catch{}await new Promise(r=>setTimeout(r,500));}
assert.ok(preview?.columns?.length);await request(`/dataset-imports/${imported.importJobId}/confirm`,'POST',{mappings:preview.columns.map(c=>({sourceColumn:c.sourceColumn,proposedVariableName:c.inferredVariableName,targetType:'STRING',measurementLevel:'NOMINAL',ignored:false}))});
await request(`/datasets/${imported.datasetId}/validate`,'POST');
const ds=await request(`/datasets/${imported.datasetId}/summary`);assert.equal(ds.recordCount ?? ds.totalRecords,4);
const run=await request(`/projects/${research.id}/analysis-runs`,'POST',{objectiveId:objective.id,datasetId:imported.datasetId,title:'Backend categorical counts',analysisType:'DATASET_PROFILE',parametersJson:JSON.stringify({variables:preview.columns.map(c=>c.inferredVariableName)})});
assert.notEqual((await request(`/projects/${research.id}/analysis-intelligence`)).objectives[0].status,'COMPLETE');
const payload=JSON.stringify(ds);const result=await request(`/analysis-runs/${run.id}/complete`,'POST',{summary:'Exact backend dataset profile for a labelled synthetic acceptance fixture.',resultPayloadJson:payload,generatedBy:'IMPORTED'});
assert.equal((await request(`/analysis-runs/${run.id}/results`))[0].resultPayloadJson,payload);
const finding=await request(`/projects/${research.id}/findings`,'POST',{objectiveId:objective.id,analysisResultIds:[result.id],type:'DESCRIPTIVE',title:'Fixture profile finding',findingText:'The uploaded synthetic fixture is described by the linked backend profile. No population inference is asserted.',resultValueSnapshot:'untrusted replacement',origin:'USER'});
assert.equal(finding.resultValueSnapshot,payload);await request(`/findings/${finding.id}/approve`,'POST');
assert.equal((await request(`/projects/${research.id}/analysis-intelligence`)).objectives[0].status,'COMPLETE');
const trace=await request(`/projects/${research.id}/traceability-matrix`);assert.ok(trace.structured.rows[0].entities.some(e=>e.id===finding.id));
const requirement=await request(`/projects/${software.id}/work/requirements`,'POST',{type:'FUNCTIONAL',title:'Store objective traceability',priority:'HIGH',status:'CONFIRMED',required:true,linkedObjectiveIds:[softwareObjective.id]});
const test=await request(`/projects/${software.id}/work/records`,'POST',{kind:'TEST_CASE',title:'Check persisted links',status:'NOT_EXECUTED',required:true,testType:'SYSTEM',expectedResult:'The persisted link is retrievable',actualResult:'',linkedRequirementId:requirement.id,linkedObjectiveId:softwareObjective.id,evidenceIds:[]});
const softwareReadiness=await request(`/projects/${software.id}/readiness`);assert.ok(softwareReadiness.issues.some(i=>i.code==='TEST_EVIDENCE_MISSING'&&i.entityId===test.id));assert.equal(softwareReadiness.nextActions[0].code,'TEST_RESULT_MISSING');
const observedTrace=await request(`/projects/${software.id}/traceability-matrix`);
assert.ok(observedTrace.structured.rows[0].entities.some(e=>e.id===test.id));
const note=await request(`/projects/${software.id}/evidence/structured`,'POST',{evidenceType:'USER_NOTE',caption:'Observed live traceability API acceptance',description:`The traceability API returned test ${test.id} under objective ${softwareObjective.id} after it was linked to requirement ${requirement.id}. This note records the actual assertion executed by verify-phase3.mjs.`,metadataJson:JSON.stringify(observedTrace.structured.rows[0])});
const report=await request(`/projects/${software.id}/reports/ensure`,'POST');
const destination=(await summary(software.id)).reportSections.find(s=>s.semanticPurpose==='TESTING') ?? (await summary(software.id)).reportSections[0];assert.ok(destination);
await request(`/projects/${software.id}/work/records/${test.id}`,'PUT',{...test,status:'PASSED',actualResult:`Observed traceability response contains test ${test.id} under its objective, verified by an API assertion.`,evidenceIds:[note.id],linkedReportSectionId:destination.sectionId,expectedVersion:test.version});
const resolved=await request(`/projects/${software.id}/readiness`);assert.ok(!resolved.issues.some(i=>['TEST_RESULT_MISSING','TEST_EVIDENCE_MISSING'].includes(i.code)&&i.entityId===test.id));
assert.ok((await request(`/projects/${software.id}/traceability-matrix`)).structured.rows[0].entities.some(e=>e.type==='REPORT_SECTION'&&e.id===destination.sectionId));
await request(`/report-sections/${destination.sectionId}`,'PATCH',{content:'The live API acceptance verified that the stored requirement and test are visible under the objective. The linked observation note records the assertion and identifiers.',plainText:'The live API acceptance verified stored requirement and test traceability. The linked observation note records the actual assertion.'});
const documented=await request(`/projects/${software.id}/readiness`);assert.ok(documented.reportReadiness>=resolved.reportReadiness);
await request(`/projects/${research.id}/traceability-links`,'POST',{sourceType:'OBJECTIVE',sourceId:objective.id,targetType:'REQUIREMENT',targetId:requirement.id,relationshipType:'ADDRESSED_BY'},400);
await request(`/projects/${software.id}/analysis-runs`,'POST',{objectiveId:softwareObjective.id,datasetId:imported.datasetId,title:'Foreign dataset rejected',analysisType:'DATASET_PROFILE'},400);
const after=await request(`/projects/${research.id}/readiness`);assert.ok(after.categories.find(c=>c.key==='ANALYSIS').completedItems>(initial.categories.find(c=>c.key==='ANALYSIS')?.completedItems ?? 0));
await request(`/projects/${research.id}/next-actions`);assert.deepEqual(await request(`/projects/${research.id}/ai-usage-summary`),usage);
console.log('PASS live objective plan, dataset validation, backend profile provenance, exact finding snapshot, approval, traceability, readiness refresh, required test warnings and evidence resolution, saved report linkage, next-action priority, cross-project rejection, zero-credit deterministic reads');
console.log(JSON.stringify({researchProjectId:research.id,softwareProjectId:software.id}));
