// Runs exclusively against the disposable Phase 6 database/backend.
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { execFileSync } from 'node:child_process';
const base=process.env.PHASE6_API_BASE||'http://localhost:8106/api/v1';
assert.match(base,/^http:\/\/(localhost|127\.0\.0\.1):8106\/api\/v1$/);
let token;
export async function request(path,method='GET',body,expected) {
 const form=body instanceof FormData;
 const r=await fetch(base+path,{method,signal:AbortSignal.timeout(120000),headers:{...(token?{Authorization:`Bearer ${token}`} :{}),...(!form?{'Content-Type':'application/json'}:{})},body:body==null?undefined:form?body:JSON.stringify(body)});
 const raw=await r.text();let data;try{data=JSON.parse(raw)}catch{data=raw}
 assert.ok(expected?expected.includes(r.status):r.ok,`${method} ${path}: ${r.status} ${raw.slice(0,2000)}`);return data;
}
const creds={email:`phase6-final-${crypto.randomUUID()}@example.test`,password:`Accept@${crypto.randomUUID()}7`};
await request('/auth/register','POST',{...creds,firstName:'Release',lastName:'Acceptance',locale:'en'});
const login=await request('/auth/login','POST',creds);token=login.accessToken;
const ws=await request('/workspaces/personal/ensure','POST');
// Bootstrap a TEST-only administrator, then use the existing audited complimentary-grant API.
assert.match(login.user.id,/^[0-9a-f-]{36}$/);
execFileSync('psql',['-X','-h','127.0.0.1','-p','5546','-U','phase6','-d','research_assistant_phase6_test','-v','ON_ERROR_STOP=1','-c',`INSERT INTO system_user_roles(id,user_id,role) VALUES('${crypto.randomUUID()}','${login.user.id}','SYSTEM_ADMIN')`],{stdio:'pipe'});
await request('/admin/complimentary-access','POST',{workspaceId:ws.id,planCode:'STUDENT',type:'OTHER',reason:'Disposable Phase 6 entitled PDF acceptance; no payment or revenue',expiresAt:new Date(Date.now()+86400000).toISOString()});
const output=[];
for(const software of [true,false]) {
 const p=await request(`/workspaces/${ws.id}/projects`,'POST',{title:`Phase 6 ${software?'software':'quantitative'} finalization acceptance`,workspaceType:'ACADEMIC_PROJECT',projectType:software?'SOFTWARE_SYSTEM_DEVELOPMENT':'RESEARCH_BASED_PROJECT'});
 const root=`/projects/${p.id}`;
 if(software)await request(`${root}/template-selection`,'POST',{templateId:'00000000-0000-0000-0000-000000000578'});
 await request(`${root}/research-design`,'PUT',{problemStatement:'Determine whether deterministic numerical analysis preserves reproducible recorded observations and complete traceable reporting.',objectives:['Verify the mean of a controlled numeric sequence'],questions:['What is the mean of the controlled numeric sequence?'],hypotheses:[]});
 await request(`${root}/brief`,'PATCH',{problemBeingAddressed:'Reproducible numerical evidence requires an immutable source and traceable report.',proposedSolution:'Exercise the implemented dataset snapshot and deterministic analysis workflow.',scope:'Controlled synthetic measurements only; no participants, deployment or performance study.',targetUsers:['Release verifier'],scopeBoundaries:['Synthetic acceptance data only'],coreFeatures:['Immutable analysis provenance']});
 const report=await request(`${root}/reports/ensure`,'POST');
 const initial=await request(`${root}/project-intelligence`);const objective=initial.objectives[0];
 const req=software?await request(`${root}/work/requirements`,'POST',{type:'FUNCTIONAL',priority:'HIGH',title:'Calculate and retain an exact reproducible mean',description:'The sequence 1,2,3,4,5 must yield mean 3, variance 2.5, and an immutable dataset revision.',status:'CONFIRMED',required:true,linkedObjectiveIds:[objective.id]}):null;
 const facts={
  'System Architecture':'React clients call the Spring API, which authorizes project access and persists results in PostgreSQL.',
  'System Components':'Dataset import, revision capture, deterministic analysis, readiness and report compiler are separate services.',
  'Component Responsibilities':'The importer validates values; the revision service freezes them; statistics computes results; the report compiler saves text.',
  'Communication / Integration':'Authenticated REST requests carry project and resource identifiers; PostgreSQL transactions bind execution and provenance.',
  'Security Boundaries':'Workspace/project membership is checked on the server; selected dataset/result relations must belong to the project.',
  'Technology / Tools':'Java 21, Spring Boot, PostgreSQL, Flyway, Apache Commons Math and a React/TypeScript client.',
  'Database Technology':'PostgreSQL with additive Flyway migrations and Hibernate schema validation.',
  'Database Entities':'A project owns datasets, revisions, analysis runs, results, findings and reports.',
  'Database Relationships':'A run references a project dataset revision and results reference the same run/project; report sections belong through chapters.',
  'Schema Notes':'UUID primary keys identify records. Revision snapshots persist ordered variable definitions and typed values.',
  'Data Dictionary':'score is a required decimal ratio variable; five rows contain the controlled sequence 1 through 5.',
  'Normalization Decisions':'Live records/values are normalized; immutable revision JSON is a deliberate reproducibility snapshot.',
  'Methodology':'Controlled numerical verification uses a synthetic five-value sequence and a known arithmetic expectation, without human participants.',
  'Research Design':'A reproducibility case study of deterministic calculations; results describe this fixture only.',
 };
 for(const [label,value] of Object.entries(facts))await request(`${root}/decisions`,'POST',{label,value,origin:'USER_APPROVED'});
 const f=new FormData();f.set('file',new Blob(['score\n1\n2\n3\n4\n5\n'],{type:'text/csv'}),'controlled-sequence.csv');
 const imported=await request(`${root}/datasets/import`,'POST',f);
 await request(`/dataset-imports/${imported.importJobId}/confirm`,'POST',{mappings:[{sourceColumn:'score',proposedVariableName:'score',targetType:'DECIMAL',measurementLevel:'RATIO',ignored:false}]});
 await request(`/datasets/${imported.datasetId}/validate`,'POST');const vars=await request(`/datasets/${imported.datasetId}/variables`);
 const run=await request(`${root}/analysis-runs`,'POST',{objectiveId:objective.id,datasetId:imported.datasetId,title:'Observed deterministic mean acceptance',analysisType:'DESCRIPTIVE',parametersJson:JSON.stringify({variableIds:[vars[0].id],alpha:.05,paired:false,missingDataPolicy:'LISTWISE_DELETE'})});
 const result=await request(`/analysis-runs/${run.id}/execute`,'POST');const numbers=JSON.parse(result.resultPayloadJson).variables[0];assert.equal(numbers.mean,3);assert.equal(numbers.variance,2.5);assert.ok(result.datasetRevisionId);
 await request(`/analysis-runs/${run.id}/results`);
 const analysisResultSamplesMs=[];
 for(let sample=0;sample<5;sample++){const started=performance.now();const measured=await request(`/analysis-runs/${run.id}/results`);assert.ok(measured.some(item=>item.id===result.id));analysisResultSamplesMs.push(Number((performance.now()-started).toFixed(2)));}
 const observed=`Executed live API calculation for five controlled values [1,2,3,4,5]: mean=${numbers.mean}, sample variance=${numbers.variance}. Result ${result.id}, immutable revision ${result.datasetRevisionId}. Assertions passed in the acceptance runner.`;
 const finding=await request(`${root}/findings`,'POST',{objectiveId:objective.id,analysisResultIds:[result.id],type:'OTHER',title:'Controlled sequence result',findingText:observed,origin:'USER'});
 await request(`/findings/${finding.id}/approve`,'POST');
 const discussion=await request(`/findings/${finding.id}/discussion`,'POST',{title:'Interpretation of the controlled sequence',discussionText:'The arithmetic mean equals the known expected value 3. The sample variance 2.5 is computed from squared deviations totaling 10 divided by four. This verifies this fixture, not population inference.',limitations:'Synthetic numerical fixture; no human evaluation or generalization.',origin:'USER'});
 await request(`/discussions/${discussion.id}/approve`,'POST');
 const conclusion=await request(`${root}/conclusions`,'POST',{objectiveId:objective.id,type:'OBJECTIVE_SPECIFIC',findingIds:[finding.id],title:'Bounded reproducibility conclusion',conclusionText:'The recorded deterministic result agrees with the arithmetic expectation for this controlled sequence. The immutable revision identifies the exact source; this does not establish correctness for every possible dataset.',origin:'USER'});
 await request(`/conclusions/${conclusion.id}/approve`,'POST');
 const recommendation=await request(`${root}/recommendations`,'POST',{type:'TECHNICAL',title:'Retain source provenance',recommendationText:'Retain immutable revisions and compare future changes against independent numeric expectations before publication.',findingIds:[finding.id],conclusionIds:[conclusion.id],origin:'USER'});
 await request(`/recommendations/${recommendation.id}/approve`,'POST');
 const note=await request(`${root}/evidence/structured`,'POST',{evidenceType:'USER_NOTE',caption:'Observed deterministic acceptance assertion',description:observed,metadataJson:JSON.stringify({runId:run.id,resultId:result.id,mean:numbers.mean,variance:numbers.variance})});
 // Upload actual reviewable SVG artifacts for required diagrams and observed output.
 const diagram='<svg xmlns="http://www.w3.org/2000/svg" width="900" height="120"><rect width="900" height="120" fill="white"/><text x="20" y="65" font-size="20">Project -> Dataset -> Immutable revision -> Run -> Result -> Report</text></svg>';
 for(const type of software?['ARCHITECTURE_DIAGRAM','ER_DIAGRAM','SCREENSHOT','SYSTEM_OUTPUT','TEST_RESULT']:['DATASET_RESULT']) {
  let bytes=diagram,mime='image/svg+xml',extension='svg';
  const empirical=['SCREENSHOT','SYSTEM_OUTPUT','TEST_RESULT','DATASET_RESULT'].includes(type);
  if(empirical)bytes=`<svg xmlns="http://www.w3.org/2000/svg" width="1100" height="240"><rect width="1100" height="240" fill="white"/><text x="20" y="45" font-size="20">Observed live assertion: N=5, mean=${numbers.mean}, sample variance=${numbers.variance}; PASS</text><text x="20" y="90" font-size="16">Run ${run.id}</text><text x="20" y="125" font-size="16">Result ${result.id}</text><text x="20" y="160" font-size="16">Immutable revision ${result.datasetRevisionId}</text></svg>`;
  if(type==='SCREENSHOT'){
   const {chromium}=await import(process.env.PLAYWRIGHT_MODULE||'playwright');const browser=await chromium.launch({headless:true});
   try{const page=await browser.newPage();const captured=JSON.stringify({assertions:{expectedMean:3,observedMean:numbers.mean,expectedVariance:2.5,observedVariance:numbers.variance,passed:true},liveResponse:result},null,2);await page.setContent(`<h1>Live acceptance harness output</h1><p>Real API response; synthetic input sequence. No product UI screenshot is implied.</p><pre>${captured.replaceAll('&','&amp;').replaceAll('<','&lt;')}</pre>`);bytes=await page.screenshot({fullPage:true});mime='image/png';extension='png';}finally{await browser.close();}
  }
  const form=new FormData();form.set('file',new Blob([bytes],{type:mime}),`${type.toLowerCase()}.${extension}`);form.set('evidenceType',type);form.set('caption',empirical?`${type}: observed live acceptance harness output`:`${type}: controlled acceptance source/result relationship`);form.set('description',empirical?observed:'Hand-authored schematic of the actual acceptance entity/service relationship; not an empirical chart.');
  await request(`${root}/evidence/upload`,'POST',form);
 }
 if(software){
  await request(`${root}/work/records`,'POST',{kind:'IMPLEMENTATION',title:'Existing deterministic analysis workflow exercised',status:'VERIFIED',required:true,implementationNotes:'The current REST implementation imported five values, captured a revision and returned the exact asserted result. This record documents the exercised existing code path.',linkedRequirementId:req.id,linkedObjectiveId:objective.id,linkedReportSectionId:initial.reportSections.find(s=>s.semanticPurpose==='IMPLEMENTATION')?.sectionId,evidenceIds:[note.id]});
  await request(`${root}/work/records`,'POST',{kind:'TEST_CASE',title:'Exact mean and variance live acceptance',status:'PASSED',required:true,testType:'INTEGRATION',expectedResult:'Mean 3; sample variance 2.5; immutable revision present.',actualResult:observed,linkedRequirementId:req.id,linkedObjectiveId:objective.id,linkedReportSectionId:initial.reportSections.find(s=>s.semanticPurpose==='TESTING')?.sectionId,evidenceIds:[note.id]});
 }
 const reference=await request(`${root}/references`,'POST',{type:'BOOK',title:'Statistical Methods',publicationYear:1989,publisher:'Iowa State University Press',edition:'8',metadataStatus:'VERIFIED',origin:'USER',authors:[{familyName:'Snedecor',givenName:'George W.',role:'AUTHOR'},{familyName:'Cochran',givenName:'William G.',role:'AUTHOR'}]});
 assert.ok(reference.citationReady,JSON.stringify(reference.metadataIssues));
 const structure=await request(`/reports/${report.id}/structure`);
 const flatten=items=>items.flatMap(s=>[s,...flatten(s.subsections||s.children||[])]);const sections=structure.chapters.flatMap(c=>flatten(c.sections));
 const prose={BACKGROUND:'Reproducibility requires exact source data and an identifiable computation. This acceptance project examines one controlled numerical fixture in the existing application.',PROBLEM_STATEMENT:'A result without a frozen source cannot be reproduced reliably. The bounded problem here is retaining five known values and their exact deterministic calculation.',OBJECTIVES:'Verify the mean of a controlled numeric sequence by importing five observations, executing deterministic descriptive statistics and retaining a revision-linked result.',METHODOLOGY:facts.Methodology,SYSTEM_DESIGN:facts['System Architecture'],SYSTEM_REQUIREMENTS:req?.description||'An analysis must identify its dataset, objective and immutable revision.',IMPLEMENTATION:'The existing import and execution endpoints processed the fixture and persisted the observed result. The linked work record and assertion note identify the exercised implementation.',TESTING:observed,FINDINGS:observed,DISCUSSION:discussion.discussionText||'The observed mean agrees with the arithmetic expectation 3; sample variance is 2.5. Interpretation is restricted to this controlled fixture.',CONCLUSIONS:conclusion.conclusionText||'The controlled sequence result is reproducible through its immutable source revision.',RECOMMENDATIONS:recommendation.recommendationText||'Retain immutable source revisions and independent numeric expectations.',LITERATURE_REVIEW:'The reference Statistical Methods by Snedecor and Cochran (1989), eighth edition, provides the statistical context for descriptive summaries. The arithmetic comparison in this project is independently computed; no external empirical claim is borrowed.',REFERENCES:'Snedecor, G. W., & Cochran, W. G. (1989). Statistical Methods (8th ed.). Iowa State University Press.'};
 const front={TITLE_PAGE:`${p.title}. Release Acceptance. Controlled numerical verification report, 2026.`,ABSTRACT:`Five controlled observations were imported and analyzed through the existing application. The recorded mean is 3 and sample variance is 2.5. A source revision, approved finding and bounded interpretation connect the input to the report. This is a reproducibility acceptance case, not a participant or deployment study.`,ACKNOWLEDGEMENTS:'This verification used no recruited participants or external study contributors. The software libraries are acknowledged through the documented technology choices.',TABLE_OF_CONTENTS:'The document follows the saved chapter and section hierarchy; numbered content is supplied by the deterministic document compiler.',LIST_OF_FIGURES:'The attached hand-authored source/result schematics document the architecture and data relationships. They are explanatory diagrams rather than measured charts.',LIST_OF_TABLES:'No empirical table is claimed in this fixture. The actual five input observations and descriptive result are retained in the dataset and analysis payload.',SIGNIFICANCE:'This bounded acceptance case demonstrates a reviewable connection between saved data and a numerical result. It provides a regression example for release verification, without establishing population-level effectiveness.',SCOPE:'Only the synthetic sequence 1 through 5 is analyzed. No participants, production deployment, causal inference or application performance claim is included.',CONCEPTUAL_FRAMEWORK:'The evidence chain separates mutable dataset values from an immutable revision, a deterministic run, a persisted result and a reviewed finding. Report prose references that saved chain.',RESEARCH_GAP:'The need addressed here is local verification of source-to-result provenance. This report makes no claim that related systems or prior research are absent.',APPENDIX:`Reproducibility appendix: input score values [1,2,3,4,5]; N=5; sum=15; squared deviations=10; mean=3; sample variance=10/4=2.5. Dataset ${imported.datasetId}; revision ${result.datasetRevisionId}; run ${run.id}.`};
 for(const section of sections){
  const text=section.heading==='Database Design'?Object.entries(facts).filter(([k])=>['Database Technology','Database Entities','Database Relationships','Schema Notes','Data Dictionary','Normalization Decisions'].includes(k)).map(([k,v])=>`${k}: ${v}`).join('\n\n')
   :prose[section.semanticPurpose]||front[section.semanticPurpose]||`${section.heading} records the bounded reproducibility case using source revision ${result.datasetRevisionId}. The documented objective is supported by the observed five-value mean 3 and sample variance 2.5, with no inference beyond these observations.`;
  await request(`/report-sections/${section.id}`,'PATCH',{content:text,plainText:text,origin:'USER'});
 }
 await request(`/reports/${report.id}/title-page/details`,'POST',{title:p.title,authorName:'Release Acceptance Harness',studentId:'SYNTHETIC-ACCEPTANCE',institutionName:'Controlled Release Verification Fixture',departmentName:'Software Quality Verification',degreeProgram:'Controlled acceptance report',supervisorName:'Automated Regression Harness',academicYear:'2026',submissionYear:2026});
 const literature=sections.find(s=>s.semanticPurpose==='LITERATURE_REVIEW');
 if(literature){const formatted=await request('/references/format-citation','POST',{referenceId:reference.projectReferenceId||reference.id,style:'APA_7',context:'IN_TEXT_PARENTHETICAL'});assert.equal(formatted.metadataComplete,true);const doc={type:'doc',content:[{type:'paragraph',content:[{type:'text',text:prose.LITERATURE_REVIEW+' '},{type:'citation',attrs:{referenceId:reference.id,citationKey:reference.citationKey,label:formatted.text}}]}]};await request(`/report-sections/${literature.id}`,'PATCH',{contentJson:JSON.stringify(doc),origin:'USER'});}
 const findingsSection=sections.find(s=>s.semanticPurpose==='FINDINGS');
 if(findingsSection)await request(`${root}/traceability-links`,'POST',{sourceType:'FINDING',sourceId:finding.id,targetType:'REPORT_SECTION',targetId:findingsSection.id,relationshipType:'USED_IN'});
 await request(`/reports/${report.id}/settings`,'PATCH',{includeUncitedReferences:false});
 const refreshedReferences=await request(`/reports/${report.id}/references/refresh`,'POST');
 const chapterSections=await request(`/report-chapters/${refreshedReferences.chapterId}/sections`);
 const referenceContent=chapterSections.find(section=>section.id===refreshedReferences.id);
 assert.ok(referenceContent,'Saved references section must exist');
 assert.match(referenceContent.plainText||referenceContent.content||'',/Iowa State University Press/,'A manually cited book must survive bibliography refresh without an uploaded source document');
 const readiness=await request(`${root}/readiness`);
 fs.mkdirSync('.local-acceptance/phase6-finalization',{recursive:true});
 fs.writeFileSync(`.local-acceptance/phase6-finalization/${p.id}-readiness.json`,JSON.stringify(readiness,null,2));
 assert.equal(readiness.readyForFinalization,true,JSON.stringify(readiness.issues));
 const validation=await request(`/reports/${report.id}/validate`,'POST');assert.deepEqual(validation.errors,[]);
 const prepared=await request(`/reports/${report.id}/final-document/prepare`,'POST');assert.ok(prepared.id);
 const final=await request(`/reports/${report.id}/finalize`,'POST');assert.equal(final.status,'FINAL');
 const job=await request(`/reports/${report.id}/exports`,'POST',{format:'PDF'});
 let status=job;for(let i=0;i<60 && !['COMPLETED','FAILED'].includes(status.status);i++){await new Promise(r=>setTimeout(r,500));status=await request(`/report-exports/${job.id}`)}
 assert.equal(status.status,'COMPLETED',JSON.stringify(status));
 const download=await fetch(base+`/report-exports/${job.id}/download`,{headers:{Authorization:`Bearer ${token}`}});assert.equal(download.status,200);const bytes=Buffer.from(await download.arrayBuffer());assert.equal(bytes.subarray(0,5).toString(),'%PDF-');assert.ok(bytes.length>1000);fs.writeFileSync(`.local-acceptance/phase6-finalization/${p.id}.pdf`,bytes);
 const docxJob=await request(`/reports/${report.id}/exports`,'POST',{format:'DOCX'});
 let docxStatus=docxJob;for(let i=0;i<60&&!['COMPLETED','FAILED'].includes(docxStatus.status);i++){await new Promise(r=>setTimeout(r,500));docxStatus=await request(`/report-exports/${docxJob.id}`)}
 assert.equal(docxStatus.status,'COMPLETED',JSON.stringify(docxStatus));
 const docxDownload=await fetch(base+`/report-exports/${docxJob.id}/download`,{headers:{Authorization:`Bearer ${token}`}});assert.equal(docxDownload.status,200);const docxBytes=Buffer.from(await docxDownload.arrayBuffer());assert.equal(docxBytes.subarray(0,2).toString(),'PK');fs.writeFileSync(`.local-acceptance/phase6-finalization/${p.id}.docx`,docxBytes);
 const item={kind:software?'SOFTWARE':'QUANTITATIVE',workspaceId:ws.id,projectId:p.id,reportId:report.id,datasetId:imported.datasetId,revisionId:result.datasetRevisionId,analysisRunId:run.id,resultId:result.id,findingId:finding.id,discussionId:discussion.id,conclusionId:conclusion.id,recommendationId:recommendation.id,referenceId:reference.id,readiness:readiness.overallReadiness,validation,finalStatus:final.status,exportId:job.id,pdfBytes:bytes.length,docxExportId:docxJob.id,docxBytes:docxBytes.length,analysisResultSamplesMs};output.push(item);console.log(JSON.stringify(item));
}
fs.writeFileSync('.local-acceptance/phase6-finalization/results.json',JSON.stringify(output,null,2));
console.log('FULL SOFTWARE AND QUANTITATIVE FINALIZATION AND ENTITLED PDF ACCEPTANCE PASSED');
