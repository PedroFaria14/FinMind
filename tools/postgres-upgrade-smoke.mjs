import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { randomBytes, randomUUID } from 'node:crypto';
import { mkdirSync, writeFileSync, rmSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { join, resolve } from 'node:path';

// Starts its own old database, then changes only that disposable database's image.
const root = fileURLToPath(new URL('../', import.meta.url)), id = `${Date.now()}-${randomBytes(4).toString('hex')}`;
const project = `lumora-pg-upgrade-${id}`, work = resolve(root, '.validation/work', project);
const previous = 'postgres:17.7-alpine@sha256:bb377b7239d2774ac8cc76f481596ce96c5a6b5e9d141f6d0a0ee371a6e7c0f2';
const env = { ...process.env, POSTGRES_DB: 'lumora', POSTGRES_USER: 'lumora', POSTGRES_PASSWORD: randomBytes(24).toString('hex'),
  JWT_SECRET_BASE64: randomBytes(48).toString('base64'), WEB_PORT: '0', LUMORA_ASSISTANT_MODE: 'MOCK', GEMINI_API_KEY: '', OPENAI_API_KEY: '', OPENAI_MODEL: '',
  OPENAI_TRANSCRIPTION_MODEL: '', OPENAI_SPEECH_MODEL: '', OPENAI_SPEECH_VOICE: '' };
const secrets = [env.POSTGRES_PASSWORD, env.JWT_SECRET_BASE64];
const compose = ['compose', '-p', project, '-f', 'compose.app.yaml'];
const override = join(work, 'previous-image.json'), backup = join(work, 'fixture.dump'); let started = false, failed = false, base;
mkdirSync(work, { recursive: true }); writeFileSync(override, JSON.stringify({ services: { postgres: { image: previous } } }));
function docker(args) {
  const result = spawnSync('docker', args, { cwd: root, env, windowsHide: true, encoding: 'utf8', timeout: 900000, maxBuffer: 64 * 1024 * 1024 });
  if (result.error || result.status !== 0) {
    let message = result.stderr || ''; for (const secret of secrets) message = message.replaceAll(secret, '[redacted]');
    process.stderr.write(message); throw new Error('PostgreSQL upgrade smoke Docker operation failed');
  }
  return result.stdout.trim();
}
function run(command) { return docker([...compose, ...command]); }
function databaseId() { return run(['ps', '-q', 'postgres']); }
function sql(query, database = 'lumora') { return docker(['exec', databaseId(), 'psql', '-X', '-v', 'ON_ERROR_STOP=1', '-U', 'lumora', '-d', database, '-Atc', query]); }
function volume() {
  const container = JSON.parse(docker(['inspect', databaseId()]))[0];
  return container.Mounts.find(mount => mount.Destination === '/var/lib/postgresql/data')?.Name;
}
async function api(route, body, token, key, expected = body ? 201 : 200) {
  const response = await fetch(base + route, { method: body ? 'POST' : 'GET', headers: { ...(body ? { 'Content-Type': 'application/json' } : {}),
    ...(token ? { Authorization: `Bearer ${token}` } : {}), ...(key ? { 'Idempotency-Key': key } : {}) }, body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(40000) });
  assert.equal(response.status, expected, `Unexpected status at ${route}`); return response.json();
}
const migrationSnapshot = "SELECT coalesce(version,'') || ':' || coalesce(checksum::text,'') FROM public.flyway_schema_history ORDER BY installed_rank";
const collationQuery = "SELECT COALESCE(datcollversion,'') = COALESCE(pg_database_collation_actual_version(oid),'') FROM pg_database WHERE datname=current_database()";
try {
  console.log('PostgreSQL upgrade smoke: creating an isolated 17.7 database.'); run(['build', '--quiet']);
  docker(['pull', '--quiet', previous]);
  started = true; docker([...compose, '-f', override, 'up', '--no-build', '-d', '--wait', '--wait-timeout', '180']);
  const binding = run(['port', 'frontend', '8080']); assert.match(binding, /^127\.0\.0\.1:\d+$/); base = `http://${binding}`;
  assert.match(sql('SHOW server_version'), /^17\.7/); assert.equal(sql(collationQuery), 't');
  const originalVolume = volume(); assert.equal(originalVolume, `${project}_app_postgres_data`);
  const email = `upgrade-${randomUUID()}@example.com`, password = randomBytes(20).toString('hex'); secrets.push(email, password);
  await api('/api/auth/register', { email, password }); const session = await api('/api/auth/login', { email, password }, undefined, undefined, 200);
  const token = session.accessToken; secrets.push(token);
  const wallet = await api('/api/wallets', { name: 'Fixture de atualização' }, token);
  const income = await api('/api/categories', { name: 'Receita', type: 'INCOME' }, token), expense = await api('/api/categories', { name: 'Alimentação', type: 'EXPENSE' }, token);
  await api('/api/transactions', { walletId: wallet.id, categoryId: income.id, type: 'INCOME', amount: '100.00', occurredAt: new Date().toISOString(), description: 'Fixture descartável' }, token, randomUUID());
  const command = await api('/api/assistant/chat', { message: 'Gastei 45 hoje', timeZone: 'UTC', walletId: wallet.id, categoryId: expense.id }, token, undefined, 200);
  const confirmed = await api(`/api/assistant/commands/${command.commandId}/confirm`, {}, token, undefined, 200); assert.equal(confirmed.status, 'CONFIRMED');
  assert.equal((await api(`/api/wallets/${wallet.id}`, undefined, token)).balance, '55.00'); assert.equal(sql('SELECT count(*) FROM lumora.assistant_audit_events'), '1');
  const migrations = sql(migrationSnapshot);
  docker(['exec', databaseId(), 'pg_dump', '-U', 'lumora', '-d', 'lumora', '--format=custom', '--file=/tmp/fixture.dump']);
  docker(['cp', `${databaseId()}:/tmp/fixture.dump`, backup]);
  run(['stop', 'backend', 'postgres']);
  console.log('PostgreSQL upgrade smoke: reusing the same disposable volume with the patched 17.12 image.');
  run(['up', '-d', '--wait', '--wait-timeout', '180', 'postgres', 'backend']);
  assert.match(sql('SHOW server_version'), /^17\.12/); assert.equal(volume(), originalVolume);
  assert.equal(sql(collationQuery), 't'); assert.equal(sql(migrationSnapshot), migrations);
  let persisted;
  for (let attempt = 0; attempt < 20; attempt++) {
    const response = await fetch(`${base}/api/wallets/${wallet.id}`, { headers: { Authorization: `Bearer ${token}` }, signal: AbortSignal.timeout(10000) });
    if (response.ok) { persisted = await response.json(); break; }
    await new Promise(resolve => setTimeout(resolve, 1000));
  }
  assert.equal(persisted?.balance, '55.00'); assert.equal(persisted?.id, wallet.id);
  assert.equal((await api('/api/transactions', undefined, token)).pagination.totalItems, 2);
  const replay = await api(`/api/assistant/commands/${command.commandId}/confirm`, {}, token, undefined, 200); assert.equal(replay.transactionId, confirmed.transactionId);
  assert.equal(sql('SELECT count(*) FROM lumora.assistant_audit_events'), '1');
  // Restore the old logical backup to a separate disposable database on the new server.
  sql('CREATE DATABASE restore_check', 'postgres'); docker(['cp', backup, `${databaseId()}:/tmp/fixture.dump`]);
  docker(['exec', databaseId(), 'pg_restore', '-U', 'lumora', '-d', 'restore_check', '--exit-on-error', '/tmp/fixture.dump']);
  assert.equal(sql('SELECT balance::text FROM lumora.wallets', 'restore_check'), '55.00');
  assert.equal(sql('SELECT count(*) FROM lumora.transactions', 'restore_check'), '2');
  assert.equal(sql(migrationSnapshot, 'restore_check'), migrations); assert.equal(sql('SELECT count(*) FROM lumora.assistant_audit_events', 'restore_check'), '1');
  console.log(JSON.stringify({ result: 'PASS', previous: '17.7', current: '17.12', sameDisposableVolume: true, collationVersionMatches: true,
    migrationsUnchanged: true, balance: '55.00', ledgerEntries: 2, auditEvents: 1, confirmationReplayIdempotent: true, oldBackupRestoredOnNewVersion: true, userVolumesTouched: false, provider: 'MOCK' }));
} catch (error) { failed = true; console.error(error.message); }
finally {
  if (started) { try { run(['down', '--volumes', '--remove-orphans']); } catch { failed = true; console.error('Upgrade smoke cleanup failed for its isolated project.'); } }
  rmSync(work, { recursive: true, force: true });
}
if (failed) process.exitCode = 1;
