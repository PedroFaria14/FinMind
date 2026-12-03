import assert from 'node:assert/strict';
import { randomBytes, randomUUID } from 'node:crypto';
import { spawnSync } from 'node:child_process';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { resolve } from 'node:path';

// Owns only its randomly named project. Never reuses a user's database or credentials.
const root = fileURLToPath(new URL('../', import.meta.url));
const project = `lumora-smoke-${process.pid}-${randomBytes(4).toString('hex')}`;
const password = randomBytes(24).toString('hex'), jwt = randomBytes(48).toString('base64');
const env = { ...process.env, POSTGRES_DB: 'lumora', POSTGRES_USER: 'lumora', POSTGRES_PASSWORD: password,
  JWT_SECRET_BASE64: jwt, WEB_PORT: '0', LUMORA_ASSISTANT_MODE: 'MOCK', GEMINI_API_KEY: '', OPENAI_API_KEY: '', OPENAI_MODEL: '',
  OPENAI_TRANSCRIPTION_MODEL: '', OPENAI_SPEECH_MODEL: '', OPENAI_SPEECH_VOICE: '' };
const secrets = [password, jwt], compose = ['compose', '-p', project, '-f', 'compose.app.yaml'];
let started = false, base;
function redact(text) { for (const secret of secrets) text = text.replaceAll(secret, '[redacted]'); return text; }
function docker(args, required = true) {
  const result = spawnSync('docker', args, { cwd: root, env, encoding: 'utf8', windowsHide: true, timeout: 900000, maxBuffer: 64 * 1024 * 1024 });
  if (required && (result.error || result.status !== 0)) {
    process.stderr.write(redact((result.stderr || '') + (result.stdout || '')));
    throw new Error(`Docker operation failed (${args[0]})`);
  }
  return result;
}
function run(args) { return docker([...compose, ...args]); }
async function request(route, { token, method = 'GET', body, headers = {} } = {}) {
  return fetch(base + route, { method, headers: { ...(token ? { Authorization: `Bearer ${token}` } : {}),
    ...(body && !(body instanceof FormData) ? { 'Content-Type': 'application/json' } : {}), ...headers },
    body: body instanceof FormData ? body : body ? JSON.stringify(body) : undefined, signal: AbortSignal.timeout(40000) });
}
async function json(route, options, expected = 200) {
  const response = await request(route, options); assert.equal(response.status, expected, `Unexpected status at ${route}`);
  assert.ok(response.headers.get('Content-Type')?.includes('json'), `Not JSON: ${route}`); return response.json();
}
function wav() {
  const bytes = Buffer.alloc(32044); bytes.write('RIFF'); bytes.writeUInt32LE(32036, 4); bytes.write('WAVEfmt ', 8);
  bytes.writeUInt32LE(16, 16); bytes.writeUInt16LE(1, 20); bytes.writeUInt16LE(1, 22); bytes.writeUInt32LE(16000, 24);
  bytes.writeUInt32LE(32000, 28); bytes.writeUInt16LE(2, 32); bytes.writeUInt16LE(16, 34); bytes.write('data', 36); bytes.writeUInt32LE(32000, 40);
  return new Blob([bytes], { type: 'audio/wav' });
}
async function account() {
  const email = `smoke-${randomUUID()}@example.com`, userPassword = randomBytes(20).toString('hex'); secrets.push(email, userPassword);
  await json('/api/auth/register', { method: 'POST', body: { email, password: userPassword } }, 201);
  const login = await json('/api/auth/login', { method: 'POST', body: { email, password: userPassword } }); secrets.push(login.accessToken);
  return login.accessToken;
}
export async function smoke() {
  let failure;
  try {
    console.log('Container smoke: building isolated images.'); run(['build', '--quiet']);
    started = true; run(['up', '-d', '--wait', '--wait-timeout', '180']);
    const binding = run(['port', 'frontend', '8080']).stdout.trim(); assert.match(binding, /^127\.0\.0\.1:\d+$/); base = `http://${binding}`;
    const ids = {};
    for (const service of ['postgres', 'backend', 'frontend']) {
      const id = run(['ps', '-q', service]).stdout.trim(); assert.ok(id); ids[service] = id;
      const item = JSON.parse(docker(['inspect', id]).stdout)[0]; assert.equal(item.State.Health.Status, 'healthy');
      if (service !== 'postgres') {
        assert.notEqual(item.Config.User.split(':')[0], '0'); assert.notEqual(item.Config.User, '');
        assert.equal(item.HostConfig.ReadonlyRootfs, true); assert.ok(item.HostConfig.CapDrop.includes('ALL'));
        assert.ok(item.HostConfig.SecurityOpt.includes('no-new-privileges:true'));
        const history = docker(['history', '--no-trunc', item.Image]).stdout;
        const image = docker(['image', 'inspect', item.Image]).stdout;
        for (const secret of secrets) { assert.equal(history.includes(secret), false); assert.equal(image.includes(secret), false); }
      }
      if (service !== 'frontend') assert.ok(Object.values(item.NetworkSettings.Ports || {}).every(value => value === null));
    }
    const network = JSON.parse(docker(['network', 'inspect', `${project}_database`]).stdout)[0]; assert.equal(network.Internal, true);
    assert.equal((await request('/assistant')).status, 200); // SPA deep link, not dev-server fallback.
    assert.equal((await request('/missing-asset.js')).status, 404);
    assert.equal((await request('/actuator/env')).status, 404); assert.equal((await request('/api/users/me')).status, 401);
    const health = await request('/actuator/health/readiness', { headers: { 'X-Correlation-ID': 'container-smoke-correlation' } });
    assert.equal(health.status, 200); assert.equal(health.headers.get('X-Correlation-ID'), 'container-smoke-correlation');
    const token = await account();
    const wallet = await json('/api/wallets', { token, method: 'POST', body: { name: 'Principal fictícia' } }, 201);
    const income = await json('/api/categories', { token, method: 'POST', body: { name: 'Receita', type: 'INCOME' } }, 201);
    const expense = await json('/api/categories', { token, method: 'POST', body: { name: 'Alimentação', type: 'EXPENSE' } }, 201);
    const deposit = { walletId: wallet.id, categoryId: income.id, type: 'INCOME', amount: '100.00', occurredAt: new Date().toISOString(), description: 'Fixture isolada' };
    await json('/api/transactions', { token, method: 'POST', headers: { 'Idempotency-Key': randomUUID() }, body: deposit }, 201);
    const form = new FormData(); form.append('audio', wav(), 'recording.wav');
    const transcript = await json('/api/assistant/transcriptions', { token, method: 'POST', body: form }); assert.equal(transcript.simulated, true); assert.equal(transcript.mode, 'MOCK');
    assert.equal((await json('/api/assistant/history', { token })).items.length, 0);
    const command = await json('/api/assistant/chat', { token, method: 'POST', body: { message: transcript.transcript, timeZone: 'UTC', walletId: wallet.id, categoryId: expense.id } });
    assert.equal(command.status, 'PENDING'); assert.equal((await json(`/api/wallets/${wallet.id}`, { token })).balance, '100.00');
    const confirmed = await json(`/api/assistant/commands/${command.commandId}/confirm`, { token, method: 'POST', body: {} });
    const replay = await json(`/api/assistant/commands/${command.commandId}/confirm`, { token, method: 'POST', body: {} });
    assert.equal(confirmed.transactionId, replay.transactionId); assert.equal((await json(`/api/wallets/${wallet.id}`, { token })).balance, '55.00');
    const speech = await request('/api/assistant/speech', { token, method: 'POST', body: { commandId: command.commandId } });
    assert.equal(speech.status, 200); assert.ok(speech.headers.get('Content-Type').startsWith('audio/mpeg')); assert.equal(speech.headers.get('X-Audio-Simulated'), 'true');
    assert.equal(speech.headers.get('Cache-Control'), 'no-store'); assert.ok((await speech.arrayBuffer()).byteLength > 1000);
    const other = await account(); assert.equal((await request('/api/assistant/speech', { token: other, method: 'POST', body: { commandId: command.commandId } })).status, 404);
    const big = new FormData(); big.append('audio', new Blob([new Uint8Array(2_100_001)]), 'large.wav');
    const limited = await request('/api/assistant/transcriptions', { token, method: 'POST', body: big, headers: { 'Accept-Language': 'en' } });
    assert.equal(limited.status, 413); assert.equal((await limited.json()).code, 'ASSISTANT_AUDIO_TOO_LARGE'); assert.ok(limited.headers.get('X-Correlation-ID'));
    // Recreate the backend: both persistence and nginx's Docker DNS refresh must survive.
    run(['up', '-d', '--force-recreate', '--no-deps', '--wait', '--wait-timeout', '120', 'backend']);
    let persisted;
    for (let attempt = 0; attempt < 20; attempt++) {
      const response = await request(`/api/wallets/${wallet.id}`, { token });
      if (response.ok) { persisted = await response.json(); break; }
      await new Promise(resolve => setTimeout(resolve, 1000));
    }
    assert.equal(persisted?.balance, '55.00'); assert.equal((await json('/api/transactions', { token })).pagination.totalItems, 2);
    assert.equal((await json('/api/assistant/history', { token })).items[0].speechAvailable, false); // cache is intentionally process-local
    const runtime = docker(['logs', run(['ps', '-q', 'backend']).stdout.trim()]).stdout;
    for (const secret of secrets) assert.equal(runtime.includes(secret), false, 'Sensitive content in application logs');
    // Dependency outage must be a 503 JSON response, never the SPA index.
    run(['stop', 'postgres']);
    const unavailable = await request('/api/assistant/history', { token }); assert.equal(unavailable.status, 503);
    assert.equal((await unavailable.json()).code, 'ASSISTANT_DATABASE_UNAVAILABLE');
    const report = { result: 'PASS', services: 3, backendAndFrontendNonRoot: true, readOnly: true, capabilitiesDropped: true,
      onlyLoopbackFrontendPublished: true, realPostgres: true, source: 'Docker builds', provider: 'MOCK', paidCalls: 0,
      transcription: true, mp3: true, financialConfirmation: true, replayIdempotent: true, foreignSpeech: 404, oversizedUpload: 413,
      persistenceAfterRecreate: true, dnsRefresh: true, databaseOutage: 503, spaDeepLink: true };
    console.log(JSON.stringify(report)); return report;
  } catch (error) {
    failure = error;
    if (started) { const result = docker([...compose, 'logs', '--no-color'], false); process.stderr.write(redact((result.stdout || '') + (result.stderr || ''))); }
  } finally {
    if (started) {
      const cleanup = docker([...compose, 'down', '--volumes', '--remove-orphans'], false);
      if (cleanup.status !== 0) failure ??= new Error('Smoke cleanup failed; remove only the isolated smoke project');
    }
    if (failure) throw failure;
  }
}
if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  await smoke();
}
