import { test } from 'node:test';
import assert from 'node:assert/strict';
import { loadApprovedVex, validateApprovedVex, evaluateReportsWithVex, reportHash } from './vex-policy.mjs';
import { sha256 } from './validate-vex.mjs';
import { evaluateReports } from './image-scan-gate.mjs';

const NOW = new Date('2026-12-03T12:00:00.000Z'), DIFF = 'sha256:' + 'e'.repeat(64);
function subject(approval) { const { cve, goAdvisory, ...value } = approval.review.scope; return value; }
function rebind(approval) {
  approval.documentBytes = Buffer.from(JSON.stringify(approval.document)); approval.decisionBytes = Buffer.from(JSON.stringify(approval.decision));
  approval.review.documentSha256 = sha256(approval.documentBytes); approval.review.decisionSha256 = sha256(approval.decisionBytes);
}
function fixture(change = () => {}, bindReports = true) {
  const approval = loadApprovedVex();
  const clean = () => ({ SchemaVersion: 2, ArtifactType: 'container_image', CreatedAt: '2026-12-03T11:59:30.000Z',
    Metadata: { DiffIDs: [DIFF], ImageConfig: { os: 'linux', architecture: 'amd64' } },
    Results: [{ Target: 'Java', Type: 'jar', Class: 'lang-pkgs', Packages: [{ Name: 'fixture' }], Vulnerabilities: [] }] });
  const reports = { backend: clean(), frontend: clean(), postgres: clean() };
  reports.backend.Results[0].Vulnerabilities = ['CVE-2026-47884', 'CVE-2026-47890', 'CVE-2026-47890', 'CVE-2026-47892'].map(id => ({ Severity: 'CRITICAL', VulnerabilityID: id, PkgName: 'spring', InstalledVersion: '6.2.19' }));
  reports.postgres.Results[0] = { Target: 'usr/local/bin/gosu', Type: 'gobinary', Class: 'lang-pkgs', Packages: [{ Name: 'stdlib' }], Vulnerabilities: [{
    Severity: 'CRITICAL', VulnerabilityID: 'CVE-2025-68121', VendorIDs: ['GO-2026-4337'], PkgName: 'stdlib', PkgID: 'stdlib@v1.24.6',
    PkgIdentifier: { PURL: 'pkg:golang/stdlib@v1.24.6' }, InstalledVersion: 'v1.24.6', DataSource: { ID: 'govulndb' }, Layer: { DiffID: DIFF }, Title: 'Fixture finding retained in full',
  }] };
  const context = { schemaVersion: 1, startedAt: '2026-12-03T11:59:00.000Z', verifiedAt: '2026-12-03T11:59:59.000Z',
    reportJsonSha256: Object.fromEntries(Object.entries(reports).map(([key, report]) => [key, reportHash(report)])),
    postgres: { imageId: 'sha256:' + 'a'.repeat(64), repoDigests: ['postgres@' + approval.review.scope.imageDigest], rootFsDiffIds: [DIFF], subject: subject(approval) } };
  const value = { approval, reports, context }; change(value);
  if (bindReports) context.reportJsonSha256 = Object.fromEntries(Object.entries(reports).map(([key, report]) => [key, reportHash(report)]));
  return value;
}
function evaluate(value, now = NOW) { return evaluateReportsWithVex(value.reports, { approval: value.approval, context: value.context, now }); }

test('approval records Verificador honestly, not a verified or signed identity', () => {
  const approval = loadApprovedVex(), result = validateApprovedVex(approval, { now: NOW });
  assert.equal(result.reviewerAlias, 'Verificador'); assert.equal(result.signatureVerified, false); assert.equal(result.eligibleForClassification, false);
  assert.equal(approval.decision.identityIndependentlyVerified, false); assert.equal(approval.document.version, 2); assert.equal(approval.baseline.document.version, 1);
});
test('approval alone is insufficient: a matching live identity is required', () => {
  const approval = loadApprovedVex(); assert.equal(validateApprovedVex(approval, { now: NOW, actualArtifact: subject(approval) }).eligibleForClassification, true);
  assert.throws(() => evaluate(fixture(value => { delete value.context.postgres.subject; })));
});
test('five raw criticals remain visible and four Spring criticals still block', () => {
  const value = fixture(), result = evaluate(value);
  assert.equal(result.result, 'FAIL'); assert.deepEqual(result.totals, { rawCritical: 5, notAffected: 1, effectiveCritical: 4 });
  assert.equal(result.images.postgres.counts.CRITICAL, 1); assert.equal(result.images.postgres.effectiveCounts.CRITICAL, 0);
  assert.equal(result.images.backend.effectiveCounts.CRITICAL, 4); assert.equal(result.images.postgres.critical.length, 1);
  assert.deepEqual(result.images.postgres.notAffected[0].rawFinding, value.reports.postgres.Results[0].Vulnerabilities[0]);
});
test('only the scoped finding may be non-blocking when no other criticals exist', () => {
  const result = evaluate(fixture(value => { value.reports.backend.Results[0].Vulnerabilities = []; }));
  assert.equal(result.result, 'PASS'); assert.equal(result.rawResult, 'FAIL'); assert.equal(result.totals.rawCritical, 1); assert.equal(result.totals.notAffected, 1);
});
test('the strict raw gate is preserved and input reports are never modified', () => {
  const value = fixture(), before = structuredClone(value.reports); evaluate(value);
  assert.deepEqual(value.reports, before); assert.equal(evaluateReports(value.reports).result, 'FAIL');
});
test('a draft, revoked approval or fabricated signature is not admissible', () => {
  for (const change of [v => { v.approval.document.statements[0].status = 'under_investigation'; },
    v => { v.approval.review.review.gateUseApproved = false; }, v => { v.approval.review.review.status = 'pending'; },
    v => { v.approval.review.review.signature = 'invented'; }, v => { v.approval.decision.identityIndependentlyVerified = true; }]) {
    const value = fixture(change); rebind(value.approval); assert.throws(() => evaluate(value));
  }
});
test('changing approval author, scope or provenance fails even if hashes are rebound', () => {
  for (const change of [a => { a.document.author = 'Other'; }, a => { a.document.statements[0].vulnerability.name = 'CVE-other'; },
    a => { a.decision.reviewerAlias = 'Other'; }, a => { a.review.review.approvalReference = 'invented'; },
    a => { a.document.version = 3; }, a => { a.decision.authorizationMessages[0].text = 'invented'; }]) {
    const value = fixture(v => change(v.approval)); rebind(value.approval); assert.throws(() => evaluate(value));
  }
});
test('document and decision byte-integrity mismatches fail closed', () => {
  for (const key of ['documentBytes', 'decisionBytes']) assert.throws(() => evaluate(fixture(v => { v.approval[key] = Buffer.concat([v.approval[key], Buffer.from(' ')]); })));
});
test('validity cannot be extended by issuing an approval or editing its dates', () => {
  assert.throws(() => evaluate(fixture(), new Date('2027-01-01T20:47:13.229Z')));
  assert.throws(() => evaluate(fixture(v => { v.approval.review.validity.expiresAt = '2027-02-01T20:47:13.229Z'; })));
  const value = fixture(v => { v.approval.document.timestamp = '2026-12-04T00:00:00.000Z'; }); rebind(value.approval); assert.throws(() => evaluate(value));
});
test('invalid approval does not silently fall back to a clean PASS', () => {
  const value = fixture(v => { for (const report of Object.values(v.reports)) for (const target of report.Results) target.Vulnerabilities = []; v.approval.review.review.status = 'revoked'; });
  assert.throws(() => evaluate(value));
});
for (const [key, replacement] of Object.entries({ imageReference: 'postgres:latest', imageDigest: 'sha256:' + 'b'.repeat(64), os: 'windows', architecture: 'arm64', binaryPath: '/other/gosu', binarySha256: 'c'.repeat(64) })) {
  test(`runtime subject mismatch blocks: ${key}`, () => assert.throws(() => evaluate(fixture(v => { v.context.postgres.subject[key] = replacement; }))));
}
test('missing scan context, report hash or immutable image identity is rejected', () => {
  assert.throws(() => evaluate(fixture(v => { v.context = undefined; }, false)));
  assert.throws(() => evaluate(fixture(v => { delete v.context.reportJsonSha256.postgres; }, false)));
  assert.throws(() => evaluate(fixture(v => { delete v.context.postgres.imageId; })));
});
test('report body substitution breaks the producer binding', () => assert.throws(() => evaluate(fixture(v => { v.reports.postgres.Results[0].Packages.push({ Name: 'unexpected' }); }, false))));
test('actual image layers, OS and architecture must agree with the scanned report', () => {
  for (const change of [v => { v.reports.postgres.Metadata.DiffIDs = ['sha256:' + 'b'.repeat(64)]; },
    v => { v.reports.postgres.Metadata.ImageConfig.architecture = 'arm64'; }, v => { v.reports.postgres.Metadata.ImageConfig.os = 'windows'; },
    v => { v.context.postgres.repoDigests = []; }, v => { v.context.postgres.rootFsDiffIds = []; }]) assert.throws(() => evaluate(fixture(change)));
});
test('stale, missing or future verification and old reports are not reusable waivers', () => {
  for (const change of [v => { v.context.verifiedAt = '2026-12-03T11:50:00.000Z'; }, v => { v.context.verifiedAt = '2026-12-04T00:00:00.000Z'; },
    v => { v.context.startedAt = '2026-12-02T21:00:00.000Z'; }, v => { delete v.context.verifiedAt; },
    v => { v.reports.postgres.CreatedAt = '2026-12-02T19:34:00.000Z'; }, v => { delete v.reports.frontend.CreatedAt; }]) assert.throws(() => evaluate(fixture(change)));
});
for (const [name, change] of [
  ['CVE', v => { v.VulnerabilityID = 'CVE-OTHER'; }], ['package', v => { v.PkgName = 'other'; }], ['version', v => { v.InstalledVersion = 'v1.24.5'; }],
  ['package ID', v => { v.PkgID = 'other'; }], ['purl', v => { v.PkgIdentifier.PURL = 'other'; }], ['advisory alias', v => { v.VendorIDs = []; }],
  ['data source', v => { v.DataSource.ID = 'other'; }], ['unrelated layer', v => { v.Layer.DiffID = 'sha256:' + 'b'.repeat(64); }],
]) {
  test(`a different raw finding is not waived: ${name}`, () => {
    const result = evaluate(fixture(v => change(v.reports.postgres.Results[0].Vulnerabilities[0])));
    assert.equal(result.result, 'FAIL'); assert.equal(result.totals.notAffected, 0); assert.equal(result.totals.effectiveCritical, 5);
  });
}
for (const [key, replacement] of Object.entries({ Target: 'usr/local/bin/other', Type: 'other', Class: 'os-pkgs' })) {
  test(`a different component target is not waived: ${key}`, () => {
    const result = evaluate(fixture(v => { v.reports.postgres.Results[0][key] = replacement; })); assert.equal(result.totals.notAffected, 0); assert.equal(result.result, 'FAIL');
  });
}
test('the same CVE in another image still blocks and duplicate gosu matches are ambiguous', () => {
  const other = fixture(v => { v.reports.frontend.Results[0] = structuredClone(v.reports.postgres.Results[0]); });
  assert.deepEqual(evaluate(other).totals, { rawCritical: 6, notAffected: 1, effectiveCritical: 5 });
  assert.throws(() => evaluate(fixture(v => { v.reports.postgres.Results[0].Vulnerabilities.push(structuredClone(v.reports.postgres.Results[0].Vulnerabilities[0])); })));
});
