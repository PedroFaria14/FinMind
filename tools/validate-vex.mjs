import { readFileSync, statSync } from 'node:fs';
import { createHash, randomBytes } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { isDeepStrictEqual } from 'node:util';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { resolve } from 'node:path';

export const VEX_PATH = 'Docs/security/vex/drafts/gosu-cve-2025-68121.openvex.json';
export const REVIEW_PATH = 'Docs/security/vex/drafts/gosu-cve-2025-68121.review.json';
export const EVIDENCE_PATH = 'Docs/security/evidence/gosu-cve-2025-68121.json';
const ROOT = fileURLToPath(new URL('../', import.meta.url));
const DOCUMENT_ID = 'urn:uuid:345309d2-8143-4b40-997d-e6f662e16856';
const OBSERVED_AT = '2026-12-02T20:47:13.229Z';
const IMAGE_HEX = 'f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73';
const BINARY_HEX = 'b1892636c281590f34bc63c1118f058cd9de66c4ea463772e3909672d8b302ac';
const SCOPE = Object.freeze({ cve: 'CVE-2025-68121', goAdvisory: 'GO-2026-4337',
  imageReference: `postgres:17.12-alpine3.24@sha256:${IMAGE_HEX}`, imageDigest: `sha256:${IMAGE_HEX}`,
  os: 'linux', architecture: 'amd64', binaryPath: '/usr/local/bin/gosu', binarySha256: BINARY_HEX });
const PURL = `pkg:oci/postgres@sha256%3A${IMAGE_HEX}?arch=amd64&repository_url=docker.io%2Flibrary%2Fpostgres&tag=17.12-alpine3.24`;
export const sha256 = bytes => createHash('sha256').update(bytes).digest('hex');
function requireValue(condition, message) { if (!condition) throw new Error(message); }
function fields(value, expected, label) {
  requireValue(value && typeof value === 'object' && !Array.isArray(value)
    && isDeepStrictEqual(Object.keys(value).sort(), [...expected].sort()), `Missing or unexpected fields: ${label}`);
}
function same(value, expected, label) { requireValue(isDeepStrictEqual(value, expected), `Invalid or divergent ${label}`); }
function text(value, label) { requireValue(typeof value === 'string' && value.trim().length > 0, `Missing ${label}`); }
function iso(value, label) {
  requireValue(typeof value === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$/.test(value)
    && Number.isFinite(Date.parse(value)) && new Date(value).toISOString() === value, `Invalid ${label}`);
  return Date.parse(value);
}
function parse(bytes) {
  requireValue(Buffer.isBuffer(bytes) && bytes.length > 0 && bytes.length <= 262144, 'Invalid or oversized VEX evidence file');
  const value = bytes.toString('utf8'); requireValue(Buffer.from(value, 'utf8').equals(bytes), 'Invalid UTF-8 evidence');
  return JSON.parse(value);
}
export function loadVexDraft(root = ROOT) {
  function read(path) { const absolute = resolve(root, path); requireValue(statSync(absolute).size <= 262144, 'Oversized VEX evidence file'); return readFileSync(absolute); }
  const documentBytes = read(VEX_PATH), evidenceBytes = read(EVIDENCE_PATH);
  return { document: parse(documentBytes), review: parse(read(REVIEW_PATH)), evidence: parse(evidenceBytes), documentBytes, evidenceBytes };
}

/** Narrow, offline contract validator for one draft. It never grants an exception or validates a signature. */
export function validateVexDraft(bundle, { now = new Date(), actualArtifact, forGate = false } = {}) {
  requireValue(forGate === false, 'A draft cannot authorize gate consumption');
  const { document, review, evidence, documentBytes, evidenceBytes } = bundle;
  same(document, parse(documentBytes), 'document bytes'); same(evidence, parse(evidenceBytes), 'evidence bytes');
  fields(document, ['@context', '@id', 'author', 'role', 'timestamp', 'version', 'statements'], 'OpenVEX document');
  same(document['@context'], 'https://openvex.dev/ns/v0.2.0', 'OpenVEX context'); same(document['@id'], DOCUMENT_ID, 'document ID'); same(document.version, 1, 'document version');
  same(document.author, 'Lumora AI project (AI-assisted draft; maintainer review pending)', 'draft author');
  same(document.role, 'Unapproved draft document creator', 'draft role');
  requireValue(Array.isArray(document.statements) && document.statements.length === 1, 'Draft must contain exactly one statement');
  const statement = document.statements[0]; fields(statement, ['vulnerability', 'products', 'status', 'status_notes'], 'statement');
  same(statement.vulnerability, { '@id': `https://www.cve.org/CVERecord?id=${SCOPE.cve}`, name: SCOPE.cve, aliases: [SCOPE.goAdvisory] }, 'CVE scope');
  same(statement.status, 'under_investigation', 'unapproved statement status');
  requireValue(typeof statement.status_notes === 'string' && statement.status_notes.startsWith('DRAFT: unsigned and not approved'), 'Missing draft warning');
  same(statement.products, [{ '@id': PURL, identifiers: { purl: PURL }, hashes: { 'sha-256': IMAGE_HEX },
    subcomponents: [{ '@id': `urn:lumora:binary:gosu:linux:amd64:sha256:${BINARY_HEX}`, hashes: { 'sha-256': BINARY_HEX } }] }], 'product identity');

  fields(review, ['schemaVersion', 'documentId', 'documentPath', 'documentSha256', 'evidencePath', 'evidenceSha256', 'review', 'validity', 'scope', 'proposedStatement'], 'review metadata');
  same(review.schemaVersion, 1, 'review schema'); same(review.documentId, DOCUMENT_ID, 'review document ID');
  same(review.documentPath, VEX_PATH, 'document path'); same(review.evidencePath, EVIDENCE_PATH, 'evidence path');
  same(review.documentSha256, sha256(documentBytes), 'document SHA-256'); same(review.evidenceSha256, sha256(evidenceBytes), 'evidence SHA-256');
  same(review.scope, SCOPE, 'review scope');
  same(review.review, { status: 'pending', reviewer: null, reviewedAt: null, approvalReference: null, signature: null, gateUseApproved: false }, 'pending review');
  fields(review.proposedStatement, ['status', 'justification', 'basis'], 'proposed statement');
  same(review.proposedStatement.status, 'not_affected', 'proposed status'); same(review.proposedStatement.justification, 'vulnerable_code_not_present', 'proposed justification');
  text(review.proposedStatement.basis, 'proposed basis');
  fields(review.validity, ['basis', 'observedAt', 'expiresAt', 'maxAgeDays'], 'validity');
  same(review.validity.basis, 'evidence-observed-at', 'validity basis'); same(review.validity.observedAt, OBSERVED_AT, 'evidence observation time');
  same(review.validity.maxAgeDays, 30, 'maximum evidence age');
  const observed = iso(review.validity.observedAt, 'observedAt'), expires = iso(review.validity.expiresAt, 'expiresAt'), issued = iso(document.timestamp, 'document timestamp');
  requireValue(now instanceof Date && Number.isFinite(now.getTime()), 'Invalid validation clock');
  requireValue(expires - observed === 30 * 86400000 && observed <= issued && issued <= now.getTime(), 'Invalid, renewed or future validity window');
  requireValue(now.getTime() < expires, 'VEX evidence expired; a new analysis and review are required');

  fields(evidence, ['schemaVersion', 'recordedAt', 'subject', 'source', 'scanner', 'sourceAnalysis', 'binaryAnalysis', 'rawCaptures', 'limitations', 'references'], 'evidence snapshot');
  same(evidence.schemaVersion, 1, 'evidence schema'); same(evidence.recordedAt, OBSERVED_AT, 'recorded evidence time');
  const { cve, goAdvisory, ...subject } = SCOPE;
  same(evidence.subject, { ...subject, gosuVersion: '1.20', buildGoVersion: 'go1.24.6', cgoEnabled: false }, 'evidence subject');
  same(evidence.source, { repository: 'https://github.com/tianon/gosu', tag: '1.20', commit: '29b939aa5bd4dc588af765b8248f6e39150d2565',
    checkoutUnmodified: true, moduleChecksumsVerified: true, matchesOfficialReleaseSha256: true, byteForByteReproducibleBuildProven: false,
    dependencies: [
      { module: 'github.com/moby/sys/user', version: 'v0.4.1', sum: 'h1:RgjRlaDKi/Xmyrz4t8lyzXT6v2ooFeO/7xtchmhVWE0=' },
      { module: 'golang.org/x/sys', version: 'v0.1.0', sum: 'h1:kunALQeHf1/185U1i0GOB/fy1IPRDDpuoOOqRReG57U=' },
    ] }, 'source correspondence');
  same(evidence.scanner, { name: 'govulncheck', version: 'v1.10.0', checkerBuildGoVersion: 'go1.26.5', sourceAnalysisGoVersion: 'go1.24.6',
    sourceToolchainAutoUpgrade: false, database: 'https://vuln.go.dev', databaseLastModified: '2026-11-24T15:56:00Z', exclusionsApplied: false, upstreamExclusionWrapperUsed: false }, 'scanner configuration');
  const target = { level: 'module', module: 'stdlib', version: 'v1.24.6', package: null, function: null, fixedVersion: 'v1.24.13' };
  same(evidence.sourceAnalysis, { command: ['govulncheck', '-show', 'verbose,traces', './...'], exitCode: 0, scanLevel: 'symbol', cryptoTlsImported: false,
    knownTargetAdvisory: goAdvisory, targetFinding: target, findingsByLevel: { module: 66, package: 4, symbol: 0 } }, 'source analysis');
  same(evidence.binaryAnalysis, { command: ['govulncheck', '-mode', 'binary', '-show', 'verbose', '/evidence/gosu'], exitCode: 0, scanLevel: 'symbol',
    cryptoTlsSymbolsPresent: false, symbolsReadable: true, symbolWitnesses: ['main.main', 'main.SetupUser', 'github.com/moby/sys/user.GetExecUserPath'],
    knownTargetAdvisory: goAdvisory, targetFinding: target, findingsByLevel: { module: 64, package: 3, symbol: 0 } }, 'binary analysis');
  fields(evidence.rawCaptures, ['localDirectory', 'sha256'], 'raw capture references');
  same(evidence.rawCaptures.localDirectory, '.validation/gosu-triage/evidence-1796244347328', 'local evidence reference');
  fields(evidence.rawCaptures.sha256, ['identity.stdout.txt', 'source-dependencies.stdout.txt', 'binary-symbols.stdout.txt', 'source-text.stdout.txt', 'source-json.stdout.txt', 'binary-text.stdout.txt', 'binary-json.stdout.txt'], 'raw capture hash list');
  requireValue(Object.values(evidence.rawCaptures.sha256).every(value => typeof value === 'string' && /^[a-f0-9]{64}$/.test(value)), 'Invalid raw capture hash');
  requireValue(Array.isArray(evidence.limitations) && evidence.limitations.length >= 5 && evidence.limitations.every(value => typeof value === 'string' && value.trim()), 'Missing limitations');
  requireValue(Array.isArray(evidence.references) && evidence.references.includes('https://vuln.go.dev/ID/GO-2026-4337.json')
    && evidence.references.includes('https://github.com/tianon/gosu/releases/tag/1.20'), 'Missing official references');
  if (actualArtifact !== undefined) {
    fields(actualArtifact, Object.keys(subject), 'current artifact'); same(actualArtifact, subject, 'current artifact');
  }
  return { result: 'VALID_DRAFT', openVexStatus: statement.status, proposedStatus: review.proposedStatement.status,
    reviewStatus: 'pending', gateEligible: false, expiresAt: review.validity.expiresAt, evidenceObservedAt: OBSERVED_AT,
    artifactVerification: actualArtifact === undefined ? 'recorded-only' : 'current-artifact-verified' };
}

/** Optional local, read-only check of the current Compose subject. Does not run PostgreSQL or refresh govulncheck. */
export function verifyCurrentArtifact() {
  try {
    const exec = args => execFileSync('docker', args, { cwd: ROOT, encoding: 'utf8', windowsHide: true, timeout: 30000, maxBuffer: 4 * 1024 * 1024,
      env: { ...process.env, POSTGRES_PASSWORD: randomBytes(24).toString('hex'), JWT_SECRET_BASE64: randomBytes(48).toString('base64'), WEB_PORT: '0',
        LUMORA_ASSISTANT_MODE: 'MOCK', OPENAI_API_KEY: '', OPENAI_MODEL: '', OPENAI_TRANSCRIPTION_MODEL: '', OPENAI_SPEECH_MODEL: '', OPENAI_SPEECH_VOICE: '' }, stdio: ['ignore', 'pipe', 'pipe'] }).trim();
    const config = JSON.parse(exec(['compose', '-f', 'compose.app.yaml', 'config', '--format', 'json']));
    same(config.services?.postgres?.image, SCOPE.imageReference, 'current Compose image');
    const info = JSON.parse(exec(['image', 'inspect', SCOPE.imageReference]))[0];
    same(info.Os, SCOPE.os, 'current image OS'); same(info.Architecture, SCOPE.architecture, 'current image architecture');
    const checksum = exec(['run', '--rm', '--pull=never', '--network', 'none', '--read-only', '--user', '65534:65534', '--cap-drop', 'ALL',
      '--security-opt', 'no-new-privileges:true', '--entrypoint', 'sha256sum', SCOPE.imageReference, SCOPE.binaryPath]).split(/\s+/)[0];
    const { cve, goAdvisory, ...artifact } = SCOPE; return { ...artifact, binarySha256: checksum };
  } catch { throw new Error('Current artifact verification failed; no draft was approved'); }
}
if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  try {
    const flags = process.argv.slice(2); requireValue(flags.every(flag => ['--verify-artifact', '--for-gate'].includes(flag)), 'Unsupported validator argument');
    const bundle = loadVexDraft(); const options = { forGate: flags.includes('--for-gate') };
    validateVexDraft(bundle, options); // Fail before invoking Docker for any invalid/expired draft.
    if (flags.includes('--verify-artifact')) options.actualArtifact = verifyCurrentArtifact();
    console.log(JSON.stringify(validateVexDraft(bundle, options)));
  } catch (error) { console.error(JSON.stringify({ result: 'INVALID_DRAFT', gateEligible: false, error: error.message })); process.exitCode = 1; }
}
