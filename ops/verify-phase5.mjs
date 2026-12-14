import assert from 'node:assert/strict';

const base = process.env.PHASE5_API_BASE || 'http://localhost:8105/api/v1';
let token;
async function request(path, method = 'GET', body) {
  const response = await fetch(base + path, {
    method, signal: AbortSignal.timeout(60000),
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body == null ? undefined : JSON.stringify(body),
  });
  const result = await response.json();
  assert.ok(response.ok, `${method} ${path}: ${response.status} ${JSON.stringify(result)}`);
  return result;
}
const credentials = { email: `phase5-${crypto.randomUUID()}@example.test`, password: `Accept@${crypto.randomUUID()}7` };
await request('/auth/register', 'POST', { ...credentials, firstName: 'Phase5', lastName: 'Fixture', locale: 'en' });
token = (await request('/auth/login', 'POST', credentials)).accessToken;
const workspace = await request('/workspaces/personal/ensure', 'POST');
const project = await request(`/workspaces/${workspace.id}/projects`, 'POST', {
  title: 'Phase 5 synthetic test-outcome fixture', workspaceType: 'ACADEMIC_PROJECT', projectType: 'SOFTWARE_SYSTEM_DEVELOPMENT',
});
const usage = await request(`/projects/${project.id}/ai-usage-summary`);
for (let n = 0; n < 10; n++) {
  // Deliberately failing two assertions in a labelled fixture; these are observed synthetic outcomes.
  const expected = n, actual = n < 8 ? n : n + 1;
  const passed = actual === expected;
  const observation = `Synthetic equality assertion ${n}: expected=${expected}, actual=${actual}, passed=${passed}`;
  const evidence = await request(`/projects/${project.id}/evidence/structured`, 'POST', {
    evidenceType: 'USER_NOTE', caption: 'Observed synthetic assertion', description: observation,
    metadataJson: JSON.stringify({ expected, actual, passed }),
  });
  await request(`/projects/${project.id}/work/records`, 'POST', {
    kind: 'TEST_CASE', title: `Synthetic assertion ${n}`, status: passed ? 'PASSED' : 'FAILED', required: true,
    testType: 'UNIT', expectedResult: String(expected), actualResult: observation, evidenceIds: [evidence.id],
  });
}
const summary = await request(`/projects/${project.id}/project-intelligence`);
assert.deepEqual(summary.testingMetrics, { defined: 10, executed: 10, passed: 8, failed: 2, blocked: 0, notExecuted: 0, withEvidence: 10, withoutEvidence: 0 });
const testing = summary.modules.find(m => m.key === 'TESTING');
assert.equal(testing.checks.find(c => c.key === 'TESTING').completed, 10);
const readiness = await request(`/projects/${project.id}/readiness`);
assert.equal(readiness.issues.filter(i => i.code === 'TEST_OUTCOME_REVIEW').length, 2);
assert.equal(readiness.issues.filter(i => i.code === 'TEST_RESULT_MISSING').length, 0);
const advice = await request(`/projects/${project.id}/statistical-recommendation`, 'POST', {
  intent: 'ASSOCIATION', measurementLevels: ['NOMINAL', 'ORDINAL'], paired: false, sampleSize: 30, missingFraction: 0,
});
assert.equal(advice.recommendedMethod, 'CHI_SQUARE');
assert.ok(advice.assumptions.length);
assert.deepEqual(await request(`/projects/${project.id}/ai-usage-summary`), usage);
console.log(JSON.stringify({ projectId: project.id, testingMetrics: summary.testingMetrics, recommendation: advice.recommendedMethod }));
console.log('PASS: live synthetic execution, failure-health warnings, linked observation evidence, deterministic recommendation and unchanged AI usage.');
