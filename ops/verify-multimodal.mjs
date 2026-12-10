import assert from 'node:assert/strict';
import { mkdir, writeFile } from 'node:fs/promises';

// Uses a disposable account/project. --generate exercises paid AI APIs.
// --pdf additionally checks PDF export, requiring an export-enabled subscription.
const base=process.env.MULTIMODAL_API_BASE || 'http://127.0.0.1:8096/api/v1';
let token=process.env.MULTIMODAL_ACCESS_TOKEN,project;
if(process.env.MULTIMODAL_WORKSPACE_ID&&!token)throw Error('Set MULTIMODAL_ACCESS_TOKEN locally when selecting an existing workspace.');
async function api(path,method='GET',body) {
  const response=await fetch(base+path,{method,headers:{...(body instanceof FormData?{}:{'Content-Type':'application/json'}),...(token?{Authorization:`Bearer ${token}`}:{})},body:body instanceof FormData?body:body?JSON.stringify(body):undefined,signal:AbortSignal.timeout(300000)});
  const text=await response.text();const data=text?JSON.parse(text):null;
  if(!response.ok)throw Error(`${method} ${path}: HTTP ${response.status} ${data?.errorCode??data?.code??''} ${data?.message??''}`);
  return data;
}
try {
  if(!token) {
    const email=`multimodal-${crypto.randomUUID()}@example.test`,password=`Accept@${crypto.randomUUID()}7`;
    await api('/auth/register','POST',{email,password,firstName:'Multimodal',lastName:'Acceptance',locale:'en'});
    const login=await api('/auth/login','POST',{email,password});token=login.accessToken;assert.ok(token);
  }
  const workspace=process.env.MULTIMODAL_WORKSPACE_ID?{id:process.env.MULTIMODAL_WORKSPACE_ID}:await api('/workspaces/personal/ensure','POST');
  project=await api(`/workspaces/${workspace.id}/projects`,'POST',{title:'Multimodal acceptance',workspaceType:'ACADEMIC_PROJECT',projectType:'ENGINEERING_PROJECT',documentType:'PROJECT_PROPOSAL',projectBrief:{proposedSolution:'A proposed intake review and approval process',coreFeatures:['Intake','Review','Approval']}});
  const report=await api(`/projects/${project.id}/reports/ensure`,'POST');
  const chapter=await api(`/reports/${report.id}/chapters`,'POST',{type:'METHODOLOGY',title:'Multimodal acceptance',chapterNumber:9,displayOrder:99});
  const section=await api(`/report-chapters/${chapter.id}/sections`,'POST',{type:'SYSTEM_DESIGN',heading:'Proposed System Architecture',displayOrder:1,aiEnabled:true});
  const capabilities=await api(`/report-sections/${section.id}/generation-capabilities`);
  assert.ok(capabilities.supportedCommands.some(c=>c.command==='/diagram'&&c.executionSupported));
  console.log('PASS authenticated account, project, section and diagram capability');
  const png=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aWQAAAABJRU5ErkJggg==','base64');
  const form=new FormData();form.set('sectionId',section.id);form.set('file',new Blob([png],{type:'image/png'}),'reference.png');
  const reference=await api(`/projects/${project.id}/visual-references/upload`,'POST',form);
  const contentPath=`/projects/${project.id}/visual-references/${reference.id}/content`;
  const content=await fetch(base+contentPath,{headers:{Authorization:`Bearer ${token}`}});assert.equal(content.status,200);
  assert.deepEqual(Buffer.from(await content.arrayBuffer()),png);
  const unauthenticated=await fetch(base+contentPath);assert.equal(unauthenticated.status,401);
  const evidence=await api(`/projects/${project.id}/evidence`);assert.equal(evidence.length,0);
  await api(`/projects/${project.id}/visual-references/${reference.id}`,'DELETE');
  const removed=await fetch(base+contentPath,{headers:{Authorization:`Bearer ${token}`}});assert.ok(removed.status>=400);
  console.log('PASS temporary upload, exact-byte download, authentication, removal and no permanent evidence');
  if(process.argv.includes('--generate')) {
    const readSection=async()=> (await api(`/report-chapters/${chapter.id}/sections`)).find(s=>s.id===section.id);
    const before=await readSection();
    const draft=await api(`/report-sections/${section.id}/generate`,'POST',{sourceScope:'NONE',applyMode:'PREVIEW',instructions:'Write a short proposed design explanation.\n/diagram Intake[Intake] --> Review[Review]; Review --> Approval[Approval]\n/flowchart Start([Start]) --> Review{Valid?}; Review -->|Yes| Approval([Approval]); Review -->|No| Start\n/image Create a polished realistic editorial illustration of an academic review workspace representing Intake, Review and Approval. Clearly identify it as an AI-generated illustration.'});
    assert.ok(draft.previewQueryId);
    console.log('Artifact outcomes:',JSON.stringify(draft.artifacts.map(a=>({type:a.type,status:a.status,code:a.code,message:a.message}))));
    assert.deepEqual(await readSection(),before,'Preview must not modify the section');
    await mkdir('.local-acceptance/multimodal',{recursive:true});
    for(const type of ['DIAGRAM','FLOWCHART','IMAGE']) {
      const artifact=draft.artifacts.find(a=>a.type===type);
      assert.equal(artifact?.status,'READY',`${type}: ${artifact?.code??''} ${artifact?.message??''}`);
      assert.ok(artifact.node.attrs.src.startsWith('data:image/png;base64,'));
      await writeFile(`.local-acceptance/multimodal/${type.toLowerCase()}.png`,Buffer.from(artifact.node.attrs.src.split(',')[1],'base64'));
      console.log(`PASS ${type} generated by ${artifact.provenance?.provider}, PNG retained for visual review`);
    }
    assert.equal((await api(`/projects/${project.id}/evidence`)).length,0);
    await api(`/report-sections/${section.id}/generated-preview`,'POST',{queryId:draft.previewQueryId,expectedRevision:capabilities.revisionNumber});
    assert.equal((await api(`/projects/${project.id}/evidence`)).length,3);
    const persisted=await readSection();assert.ok(JSON.stringify(persisted).includes('figure'));
    const figures=await api(`/projects/${project.id}/reports/${report.id}/list-of-figures`);assert.ok(JSON.stringify(figures).includes('Figure'));
    const preview=await api(`/reports/${report.id}/preview`,'POST',{});assert.ok(preview.contentJson.includes('figure'));
    if(process.env.PLAYWRIGHT_MODULE) {
      const {chromium}=await import(process.env.PLAYWRIGHT_MODULE);
      const browser=await chromium.launch({headless:true});
      try {
        const context=await browser.newContext({viewport:{width:1440,height:1000}});
        await context.addInitScript(({login,workspace})=>{
          sessionStorage.setItem('raa.accessToken',login.accessToken);sessionStorage.setItem('raa.refreshToken',login.refreshToken);
          sessionStorage.setItem('raa.user',JSON.stringify(login.user));sessionStorage.setItem('raa.workspaceId',workspace.id);
        },{login,workspace});
        const page=await context.newPage();
        await page.goto(`${process.env.MULTIMODAL_UI_BASE||'http://127.0.0.1:5173'}/app/projects/${project.id}/report`);
        await page.getByText('Multimodal acceptance',{exact:true}).last().click();
        await page.locator('button[title="Proposed System Architecture"]').last().click();
        await page.waitForFunction(()=>Array.from(document.querySelectorAll('img')).filter(i=>i.complete&&i.naturalWidth>=512).length>=3);
        await page.screenshot({path:'target/multimodal-acceptance/document-browser.png',fullPage:true});
        console.log('PASS authenticated browser document loads all three persisted visual assets');
      } finally {await browser.close();}
    }
    for(const format of ['DOCX',...(process.argv.includes('--pdf')?['PDF']:[])]) {
      let exported=await api(`/reports/${report.id}/exports`,'POST',{format,draft:true});
      const exportDeadline=Date.now()+120000;
      while(['QUEUED','RUNNING'].includes(exported.status)&&Date.now()<exportDeadline) {
        await new Promise(resolve=>setTimeout(resolve,500));
        exported=await api(`/report-exports/${exported.id}`);
      }
      assert.equal(exported.status,'COMPLETED');
      const response=await fetch(base+`/report-exports/${exported.id}/download`,{headers:{Authorization:`Bearer ${token}`}});assert.equal(response.status,200);
      const bytes=Buffer.from(await response.arrayBuffer());assert.ok(bytes.length>1000);
      assert.equal(bytes.subarray(0,format==='PDF'?4:2).toString(),format==='PDF'?'%PDF':'PK');
      await writeFile(`.local-acceptance/multimodal/report.${format.toLowerCase()}`,bytes);
      console.log(`PASS ${format} export and authenticated download (${bytes.length} bytes)`);
    }
    console.log('PASS live generation, preview isolation, save, retrieval, numbering and compiled document preview');
  }
} finally {
  if(project&&token) {
    await api(`/projects/${project.id}/trash`,'POST');
    await api(`/projects/${project.id}/permanent`,'DELETE',{confirmation:'DELETE'});
    console.log('Disposable acceptance project purged');
  }
}
