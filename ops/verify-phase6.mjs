// Disposable acceptance fixtures only. Never point this at a production deployment.
import assert from 'node:assert/strict';
const base = process.env.PHASE6_API_BASE || 'http://localhost:8106/api/v1';
let token;
const timings = [];
async function call(path, method = 'GET', body, expected = 200) {
  const start = performance.now();
  const response = await fetch(base + path, { method, signal: AbortSignal.timeout(90000),
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body == null ? undefined : JSON.stringify(body) });
  const text = await response.text();
  const data = text ? JSON.parse(text) : null;
  assert.ok(expected === 200 ? response.ok : response.status === expected,
    `${method} ${path}: ${response.status} ${text.slice(0, 500)}`);
  return { data, ms: Math.round((performance.now() - start) * 10) / 10, bytes: text.length };
}
const credentials = { email: `phase6-${crypto.randomUUID()}@example.test`, password: `Accept@${crypto.randomUUID()}7` };
await call('/auth/register', 'POST', { ...credentials, firstName: 'Phase6', lastName: 'Disposable', locale: 'en' });
token = (await call('/auth/login', 'POST', credentials)).data.accessToken;
const ws = (await call('/workspaces/personal/ensure', 'POST')).data;
const project = (await call(`/workspaces/${ws.id}/projects`, 'POST', { title: 'Phase 6 synthetic scale fixture', workspaceType: 'ACADEMIC_PROJECT', projectType: 'SOFTWARE_SYSTEM_DEVELOPMENT' })).data;
const root = `/projects/${project.id}`;
await call(`${root}/research-design`, 'PUT', { problemStatement: 'Synthetic scale and isolation validation.', objectives: Array.from({ length: 100 }, (_, i) => `Verify synthetic objective ${i}`), questions: [], hypotheses: [] });
const intelligence = (await call(`${root}/project-intelligence`)).data;
for (let i = 0; i < 200; i++) {
  const objective = intelligence.objectives[i % intelligence.objectives.length];
  const req = (await call(`${root}/work/requirements`, 'POST', { type: 'FUNCTIONAL', priority: 'MEDIUM', title: `Synthetic requirement ${i}`, description: 'Scale fixture only', status: 'CONFIRMED', required: true, linkedObjectiveIds: [objective.id] })).data;
  const evidence = (await call(`${root}/evidence/structured`, 'POST', { evidenceType: 'USER_NOTE', caption: `Synthetic observation ${i}`, description: 'Observed synthetic fixture assertion: equality holds.' })).data;
  await call(`${root}/work/records`, 'POST', { kind: 'TEST_CASE', title: `Synthetic test ${i}`, status: 'PASSED', required: true, testType: 'UNIT', expectedResult: 'Equality', actualResult: 'Observed equality', linkedRequirementId: req.id, linkedObjectiveId: objective.id, evidenceIds: [evidence.id] });
}
const dataset = (await call(`${root}/datasets`, 'POST', { name: 'Scale dataset 1', sourceType: 'MANUAL' })).data;
await call(`${root}/datasets`, 'POST', { name: 'Scale dataset 2', sourceType: 'MANUAL' });
const report = (await call(`${root}/reports/ensure`, 'POST')).data;
const usage = (await call(`${root}/ai-usage-summary`)).data;
const endpoints = [
  ['project intelligence', `${root}/project-intelligence`], ['readiness', `${root}/readiness`],
  ['traceability', `${root}/traceability-matrix`], ['Copilot context', `${root}/copilot/context`, 'POST', { area: 'OVERVIEW', includeSources: false }],
  ['dataset summary', `/datasets/${dataset.id}/summary`], ['report structure', `/reports/${report.id}/structure`],
  ['reference list', `${root}/references`],
];
for (const [name, path, method, body] of endpoints) {
  await call(path, method, body); // warmup
  const samples = [];
  for (let n = 0; n < 5; n++) samples.push(await call(path, method, body));
  timings.push({ name, samplesMs: samples.map(s => s.ms), bytes: samples[0].bytes });
}
assert.deepEqual((await call(`${root}/ai-usage-summary`)).data, usage);
// A completely unrelated user must not read critical project resources.
const stranger = { email: `phase6-outsider-${crypto.randomUUID()}@example.test`, password: `Accept@${crypto.randomUUID()}7` };
const ownerToken = token;
token = undefined;
await call('/auth/register', 'POST', { ...stranger, firstName: 'Outside', lastName: 'Fixture', locale: 'en' });
token = (await call('/auth/login', 'POST', stranger)).data.accessToken;
for (const [, path, method, body] of endpoints) {
  const r = await fetch(base + path, { method: method || 'GET', headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' }, body: body ? JSON.stringify(body) : undefined });
  assert.ok([400,403,404].includes(r.status), `Foreign read allowed: ${path}: ${r.status}`);
}
token = ownerToken;
console.log(JSON.stringify({ projectId: project.id, objectives: 100, requirements: 200, tests: 200, evidence: 200, datasets: 2, timings, outsiderReadsRejected: endpoints.length, unchangedAiUsage: true }, null, 2));
console.log('PHASE 6 SCALE/API ACCEPTANCE PASSED; this fixture is not a complete finalized project.');
