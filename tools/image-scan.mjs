import { spawnSync } from 'node:child_process';
import { mkdirSync, writeFileSync, rmSync, chmodSync } from 'node:fs';
import { randomBytes } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { join, resolve } from 'node:path';
import { loadApprovedVex, validateApprovedVex, evaluateReportsWithVex, reportHash } from './vex-policy.mjs';

const root = fileURLToPath(new URL('../', import.meta.url));
const scanner = 'aquasec/trivy:0.77.0@sha256:6c905f47039ccead7e05e9c452b9a880e02d5a410d7eb6b70fa71fd9f7f54a36';
const id = `${Date.now()}-${randomBytes(4).toString('hex')}`, project = `lumora-scan-${id}`, cache = `${project}-cache`, temporary = `${project}-tmp`;
const directory = resolve(root, '.validation/security', id), work = resolve(root, '.validation/work', id);
const env = { ...process.env, POSTGRES_PASSWORD: randomBytes(24).toString('hex'), JWT_SECRET_BASE64: randomBytes(48).toString('base64'), LUMORA_ASSISTANT_MODE: 'MOCK',
  OPENAI_API_KEY: '', OPENAI_MODEL: '', OPENAI_TRANSCRIPTION_MODEL: '', OPENAI_SPEECH_MODEL: '', OPENAI_SPEECH_VOICE: '' };
const compose = ['compose', '-p', project, '-f', 'compose.app.yaml']; let cacheCreated = false, temporaryCreated = false, failed = false, gate;
mkdirSync(directory, { recursive: true }); mkdirSync(work, { recursive: true });
function docker(args) {
  const result = spawnSync('docker', args, { cwd: root, env, windowsHide: true, encoding: 'utf8', timeout: 900000, maxBuffer: 128 * 1024 * 1024 });
  if (result.error || result.status !== 0) {
    process.stderr.write((result.stderr || '').replaceAll(env.POSTGRES_PASSWORD, '[redacted]').replaceAll(env.JWT_SECRET_BASE64, '[redacted]'));
    throw new Error('Image scanner/build operation failed; results are not approved');
  }
  return result.stdout.trim();
}
function write(name, value) { writeFileSync(join(directory, name), JSON.stringify(value, null, 2)); }
try {
  const approval = loadApprovedVex(); validateApprovedVex(approval); // Invalid/expired approvals fail, never silently fall back to PASS.
  const startedAt = new Date().toISOString();
  console.log('Image scan: building local images; no containers with application credentials are exported.');
  docker([...compose, 'build', '--quiet']);
  const config = JSON.parse(docker([...compose, 'config', '--format', 'json']));
  const postgres = config.services.postgres.image; docker(['pull', '--quiet', postgres]);
  const names = { backend: `${project}-backend`, frontend: `${project}-frontend`, postgres };
  docker(['volume', 'create', cache]); cacheCreated = true;
  docker(['volume', 'create', temporary]); temporaryCreated = true;
  const reports = {}, images = {}, inspections = {};
  for (const [service, name] of Object.entries(names)) {
    const image = JSON.parse(docker(['image', 'inspect', name]))[0]; inspections[service] = image;
    images[service] = { id: image.Id, architecture: image.Architecture, source: name };
    const archive = join(work, `${service}.tar`); docker(['image', 'save', '-o', archive, image.Id]);
    // docker save may create a host-owned 0600 file. With CAP_DAC_OVERRIDE dropped,
    // container root cannot bypass that mode. Only this generated, secret-free archive is made readable.
    chmodSync(archive, 0o644);
    console.log(`Image scan: ${service} (Trivy vulnerability database downloads may take several minutes).`);
    // Only image archives and an isolated scanner cache are mounted. Never mount Docker's socket or .env.
    const output = docker(['run', '--rm', '--read-only', '--cap-drop', 'ALL', '--security-opt', 'no-new-privileges:true',
      '--mount', `type=volume,source=${temporary},target=/tmp`, '--mount', `type=bind,source=${work},target=/scan,readonly`,
      '--mount', `type=volume,source=${cache},target=/root/.cache/trivy`, scanner,
      'image', '--input', `/scan/${service}.tar`, '--scanners', 'vuln', '--format', 'json', '--list-all-pkgs', '--no-progress', '--timeout', '10m', '--exit-code', '0']);
    const report = JSON.parse(output); write(`${service}.json`, report); reports[service] = report;
    rmSync(archive); // Generated during this invocation only; never a user-supplied archive.
  }
  const database = JSON.parse(docker(['run', '--rm', '--network', 'none', '--read-only', '--cap-drop', 'ALL', '--entrypoint', 'cat',
    '--mount', `type=volume,source=${cache},target=/root/.cache/trivy,readonly`, scanner, '/root/.cache/trivy/db/metadata.json']));
  write('db-metadata.json', database);
  const scope = approval.review.scope, pg = inspections.postgres;
  const binarySha256 = docker(['run', '--rm', '--pull=never', '--network', 'none', '--read-only', '--user', '65534:65534', '--cap-drop', 'ALL',
    '--security-opt', 'no-new-privileges:true', '--entrypoint', 'sha256sum', pg.Id, scope.binaryPath]).split(/\s+/)[0];
  const context = { schemaVersion: 1, startedAt, verifiedAt: new Date().toISOString(),
    reportJsonSha256: Object.fromEntries(Object.entries(reports).map(([service, report]) => [service, reportHash(report)])),
    postgres: { imageId: pg.Id, repoDigests: pg.RepoDigests, rootFsDiffIds: pg.RootFS?.Layers,
      subject: { imageReference: postgres, imageDigest: postgres.split('@')[1], os: pg.Os, architecture: pg.Architecture, binaryPath: scope.binaryPath, binarySha256 } } };
  write('scan-context.json', context);
  const now = new Date();
  gate = { ...evaluateReportsWithVex(reports, { approval, context, now }), scanner, generatedAt: now.toISOString(), scannedImages: images };
  write('gate.json', gate); console.log(JSON.stringify({ result: gate.result, reports: directory, totals: gate.totals,
    counts: Object.fromEntries(Object.entries(gate.images).map(([service, data]) => [service, { raw: data.counts, effective: data.effectiveCounts }])) }));
  if (gate.result !== 'PASS') failed = true;
} catch (error) {
  failed = true; gate = { result: 'ERROR', scanner, generatedAt: new Date().toISOString(), error: error.message }; write('gate.json', gate); console.error(error.message);
} finally {
  rmSync(work, { recursive: true, force: true });
  for (const volume of [temporaryCreated ? temporary : null, cacheCreated ? cache : null].filter(Boolean)) {
    try { docker(['volume', 'rm', volume]); } catch {
      failed = true; gate = { ...gate, result: 'ERROR', cleanupError: true }; write('gate.json', gate);
      console.error('Scanner cache/temp cleanup failed; only its isolated volumes may need removal.');
    }
  }
}
if (failed) process.exitCode = 1;
