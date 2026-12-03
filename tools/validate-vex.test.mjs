import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { loadVexDraft, validateVexDraft, sha256 } from './validate-vex.mjs';
import { evaluateReports } from './image-scan-gate.mjs';

const NOW = new Date('2026-12-03T00:00:00.000Z');
function fixture(change = () => {}, rebind = true) {
  const value = loadVexDraft(); change(value);
  if (rebind) {
    value.documentBytes = Buffer.from(JSON.stringify(value.document, null, 2) + '\n');
    value.evidenceBytes = Buffer.from(JSON.stringify(value.evidence, null, 2) + '\n');
    value.review.documentSha256 = sha256(value.documentBytes); value.review.evidenceSha256 = sha256(value.evidenceBytes);
  }
  return value;
}
function check(value, options = {}) { return validateVexDraft(value, { now: NOW, ...options }); }
function reject(change) { assert.throws(() => check(fixture(change))); }
function artifact(value) {
  const { cve, goAdvisory, ...result } = value.review.scope; return result;
}

test('the project draft validates offline but can never authorize the gate', () => {
  const value = check(loadVexDraft()); assert.equal(value.result, 'VALID_DRAFT'); assert.equal(value.gateEligible, false);
  assert.equal(value.openVexStatus, 'under_investigation'); assert.equal(value.proposedStatus, 'not_affected'); assert.equal(value.artifactVerification, 'recorded-only');
});
test('matching current artifact identity is distinguished from recorded-only evidence', () => {
  const value = fixture(); const result = check(value, { actualArtifact: artifact(value) });
  assert.equal(result.artifactVerification, 'current-artifact-verified'); assert.equal(result.gateEligible, false);
});
test('explicit gate consumption is rejected even when the document is internally valid', () => assert.throws(() => check(fixture(), { forGate: true })));
test('a fabricated approval cannot turn the draft into an exception', () => reject(value => {
  value.review.review = { status: 'approved', reviewer: 'invented', reviewedAt: NOW.toISOString(), approvalReference: 'invented', signature: null, gateUseApproved: true };
}));
test('pending status with a reviewer or signature still cannot claim approval', () => {
  for (const field of ['reviewer', 'reviewedAt', 'approvalReference', 'signature']) reject(value => { value.review.review[field] = 'invented'; });
});
test('not_affected cannot be activated inside the OpenVEX draft', () => reject(value => { value.document.statements[0].status = 'not_affected'; }));
test('fixed status and alternate proposed justification are rejected', () => {
  reject(value => { value.document.statements[0].status = 'fixed'; });
  reject(value => { value.review.proposedStatement.justification = 'inline_mitigations_already_exist'; });
});
test('unexpected document fields cannot introduce a second approval channel', () => reject(value => { value.document.approved = true; }));
test('multiple statements cannot broaden the scope to other CVEs', () => reject(value => { value.document.statements.push(structuredClone(value.document.statements[0])); }));
test('CVE and aliases are exact, not a wildcard allowlist', () => {
  reject(value => { value.document.statements[0].vulnerability.name = 'CVE-2026-47884'; });
  reject(value => { value.document.statements[0].vulnerability.aliases.push('CVE-2026-47890'); });
});
test('alternate context, author and document identity are rejected', () => {
  reject(value => { value.document['@context'] = 'https://example.invalid/context'; });
  reject(value => { value.document.author = 'Approved vendor advisory'; });
  reject(value => { value.document['@id'] = 'urn:uuid:11111111-1111-4111-8111-111111111111'; });
});
test('root image and subcomponent hashes are checked independently of sidecar integrity', () => {
  reject(value => { value.document.statements[0].products[0].hashes['sha-256'] = 'a'.repeat(64); });
  reject(value => { value.document.statements[0].products[0].subcomponents[0].hashes['sha-256'] = 'b'.repeat(64); });
});
for (const [field, replacement] of Object.entries({ imageReference: 'postgres:latest', imageDigest: 'sha256:' + 'a'.repeat(64), os: 'windows', architecture: 'arm64', binaryPath: '/other/gosu', binarySha256: 'b'.repeat(64) })) {
  test(`current artifact divergence fails closed: ${field}`, () => {
    const value = fixture(), current = artifact(value); current[field] = replacement;
    assert.throws(() => check(value, { actualArtifact: current }));
  });
}
test('an incomplete current identity is rejected', () => {
  const value = fixture(), current = artifact(value); delete current.binarySha256;
  assert.throws(() => check(value, { actualArtifact: current }));
});
test('review and evidence cannot silently switch platform or digest together', () => reject(value => {
  value.review.scope.architecture = 'arm64'; value.evidence.subject.architecture = 'arm64';
}));
test('raw document edits fail integrity even if parsed content is the same', () => {
  const value = fixture(); value.documentBytes = Buffer.concat([value.documentBytes, Buffer.from('\n')]); assert.throws(() => check(value));
});
test('evidence edits without rebinding fail SHA-256 verification', () => {
  const value = fixture(); value.evidenceBytes = Buffer.concat([value.evidenceBytes, Buffer.from(' ')]); assert.throws(() => check(value));
});
test('parsed objects must match the bytes whose integrity is checked', () => {
  const value = fixture(); value.document.statements[0].status = 'not_affected'; assert.throws(() => check(value));
});
test('missing review metadata is rejected', () => {
  reject(value => { delete value.review.review; });
  const value = fixture(); delete value.review.documentSha256; assert.throws(() => check(value));
});
test('metadata paths are fixed and cannot redirect reads to secrets', () => {
  reject(value => { value.review.evidencePath = '../../.env'; }); reject(value => { value.review.documentPath = 'other-vex.json'; });
});
test('evidence expires at the exact deadline, not one second later', () => {
  const value = fixture(), deadline = new Date(value.review.validity.expiresAt);
  assert.throws(() => check(value, { now: deadline })); assert.throws(() => check(value, { now: new Date(deadline.getTime() + 1) }));
  assert.equal(check(value, { now: new Date(deadline.getTime() - 1) }).result, 'VALID_DRAFT');
});
test('extending or deleting the validity deadline fails closed', () => {
  reject(value => { value.review.validity.expiresAt = '2027-02-01T20:47:13.229Z'; }); reject(value => { delete value.review.validity.expiresAt; });
});
test('editing the issue date does not renew evidence age', () => {
  const value = fixture(item => { item.document.timestamp = '2026-12-31T00:00:00.000Z'; });
  assert.throws(() => check(value, { now: new Date('2027-01-02T00:00:00.000Z') }));
});
test('moving the evidence date and its deadline together cannot reset the recorded analysis', () => reject(value => {
  value.evidence.recordedAt = '2026-12-03T20:47:13.229Z'; value.review.validity.observedAt = value.evidence.recordedAt;
  value.review.validity.expiresAt = '2027-01-02T20:47:13.229Z';
}));
test('invalid and future clocks or timestamps do not produce valid drafts', () => {
  assert.throws(() => check(fixture(), { now: new Date('invalid') }));
  assert.throws(() => check(fixture(), { now: new Date('2026-12-02T21:11:46.757Z') }));
  reject(value => { value.document.timestamp = '2026-12-02'; });
});
test('a newer analysis toolchain cannot mask the original vulnerable Go version', () => reject(value => { value.evidence.scanner.sourceAnalysisGoVersion = 'go1.26.5'; }));
test('filters, upstream wrappers and failed command exits invalidate evidence', () => {
  reject(value => { value.evidence.scanner.exclusionsApplied = true; });
  reject(value => { value.evidence.scanner.upstreamExclusionWrapperUsed = true; });
  reject(value => { value.evidence.binaryAnalysis.exitCode = 1; });
});
test('the target advisory must be known and remain module-level only', () => {
  reject(value => { value.evidence.sourceAnalysis.knownTargetAdvisory = null; });
  reject(value => { value.evidence.binaryAnalysis.targetFinding.function = 'Handshake'; });
});
test('TLS code or unreadable symbols invalidate the recorded conclusion', () => {
  reject(value => { value.evidence.sourceAnalysis.cryptoTlsImported = true; });
  reject(value => { value.evidence.binaryAnalysis.cryptoTlsSymbolsPresent = true; });
  reject(value => { value.evidence.binaryAnalysis.symbolsReadable = false; });
});
test('source correspondence and reproduction limitations cannot be overstated', () => {
  reject(value => { value.evidence.source.moduleChecksumsVerified = false; });
  reject(value => { value.evidence.source.commit = 'a'.repeat(40); });
  reject(value => { value.evidence.source.byteForByteReproducibleBuildProven = true; });
});
test('missing limitations, references and malformed capture digests fail validation', () => {
  reject(value => { value.evidence.limitations = []; }); reject(value => { value.evidence.references = []; });
  reject(value => { value.evidence.rawCaptures.sha256['identity.stdout.txt'] = 'not-a-checksum'; });
});
test('invalid UTF-8 and excessive input sizes are rejected before content parsing', () => {
  const invalid = fixture(); invalid.documentBytes = Buffer.from([0xff]); assert.throws(() => check(invalid));
  const oversized = fixture(); oversized.evidenceBytes = Buffer.alloc(262145); assert.throws(() => check(oversized));
});
test('the existing vulnerability gate still blocks the gosu finding without consuming VEX', () => {
  assert.equal(check(fixture()).gateEligible, false);
  const clean = () => ({ SchemaVersion: 2, ArtifactType: 'container_image', Results: [{ Target: 'fixture', Packages: [{ Name: 'fixture' }], Vulnerabilities: [] }] });
  const reports = { backend: clean(), frontend: clean(), postgres: clean() };
  reports.postgres.Results[0].Vulnerabilities.push({ Severity: 'CRITICAL', VulnerabilityID: 'CVE-2025-68121', PkgName: 'stdlib', InstalledVersion: 'v1.24.6' });
  const gate = evaluateReports(reports); assert.equal(gate.result, 'FAIL'); assert.equal(gate.images.postgres.counts.CRITICAL, 1);
});
test('the CLI refuses gate use and unknown flags without writing files or running Docker', () => {
  const cli = fileURLToPath(new URL('./validate-vex.mjs', import.meta.url));
  for (const flag of ['--for-gate', '--approve']) {
    const result = spawnSync(process.execPath, [cli, flag], { encoding: 'utf8', windowsHide: true });
    assert.equal(result.status, 1); const output = JSON.parse(result.stderr.trim()); assert.equal(output.gateEligible, false); assert.equal(output.result, 'INVALID_DRAFT');
  }
});
