import assert from 'node:assert/strict';
const base = process.env.PHASE6_HEALTH_BASE || 'http://localhost:8106';
const down = process.env.PHASE6_EXPECT_DB_DOWN === 'true';
for (const [probe, expected] of [['liveness', 200], ['readiness', down ? 503 : 200]]) {
  const r = await fetch(`${base}/actuator/health/${probe}`, { signal: AbortSignal.timeout(45000) });
  const data = await r.json();
  assert.equal(r.status, expected, `${probe}: ${JSON.stringify(data)}`);
  assert.deepEqual(Object.keys(data), ['status'], 'Public health must not expose dependency details');
  console.log(`${probe}: ${r.status} ${data.status}`);
}
if (!down && process.env.PHASE6_TEST_RATE_LIMIT === 'true') {
  let limited = false;
  for (let n = 0; n < 122; n++) {
    const r = await fetch(`${base}/api/v1/auth/login`, { method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Forwarded-For': `198.51.100.${n}` }, body: '{}' });
    if (r.status === 429) {
      assert.equal(r.headers.get('Retry-After'), '60');
      assert.equal((await r.json()).errorCode, 'RATE_LIMITED');
      limited = true;
      break;
    }
    assert.equal(r.status, 400);
  }
  assert.ok(limited, 'Spoofed forwarded headers must not bypass authentication limits');
  console.log('Authentication rate limit and forwarded-header bypass rejection verified');
}
