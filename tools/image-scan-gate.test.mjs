import { test } from 'node:test';
import assert from 'node:assert/strict';
import { evaluateReports, evaluateReportsStrict } from './image-scan-gate.mjs';

const report = vulnerabilities => ({ SchemaVersion: 2, ArtifactType: 'container_image', Results: [{ Target: 'fixture', Packages: [{ Name: 'fixture' }], Vulnerabilities: vulnerabilities }] });
const reports = issues => ({ backend: report(issues), frontend: report([]), postgres: report([]) });
const issue = (severity, fixed) => ({ Severity: severity, VulnerabilityID: 'CVE-fixture', PkgName: 'fixture', InstalledVersion: '1', FixedVersion: fixed });
test('active strict gate blocks raw HIGH and CRITICAL on every image, without exceptions', () => {
  for (const service of ['backend', 'frontend', 'postgres']) for (const severity of ['HIGH', 'CRITICAL']) for (const fixed of [undefined, '2']) {
    assert.equal(evaluateReportsStrict({ ...reports([]), [service]: report([issue(severity, fixed)]) }).result, 'FAIL');
  }
});
test('strict gate preserves other findings and refuses missing inventories', () => {
  const input = reports([issue('MEDIUM'), issue('UNKNOWN')]); const before = structuredClone(input);
  assert.equal(evaluateReportsStrict(input).result, 'PASS'); assert.deepEqual(input, before);
  assert.throws(() => evaluateReportsStrict({}));
});
test('complete successful scans without vulnerabilities pass', () => assert.equal(evaluateReports(reports([])).result, 'PASS'));
test('critical findings block even if no fixed version exists', () => {
  for (const fixed of [undefined, '2']) {
    const gate = evaluateReports(reports([issue('CRITICAL', fixed)])); assert.equal(gate.result, 'FAIL'); assert.equal(gate.images.backend.counts.CRITICAL, 1);
  }
});
test('high and unknown findings stay visible and are not described as clean', () => {
  const gate = evaluateReports(reports([issue('HIGH'), issue('UNKNOWN')])); assert.equal(gate.result, 'PASS');
  assert.equal(gate.images.backend.counts.HIGH, 1); assert.equal(gate.images.backend.counts.UNKNOWN, 1);
});
test('a missing image report fails closed', () => assert.throws(() => evaluateReports({ backend: report([]), frontend: report([]) })));
test('empty and malformed scan results cannot pass', () => {
  for (const invalid of [{}, { SchemaVersion: 2, ArtifactType: 'container_image', Results: [] }, { SchemaVersion: 2, ArtifactType: 'container_image', Results: [{ Vulnerabilities: 'invalid' }] }]) {
    assert.throws(() => evaluateReports({ ...reports([]), backend: invalid }));
  }
});
test('invalid severities cannot silently escape the gate', () => assert.throws(() => evaluateReports(reports([issue('critical')]))));
test('critical findings on frontend or database also block', () => {
  for (const service of ['frontend', 'postgres']) assert.equal(evaluateReports({ ...reports([]), [service]: report([issue('CRITICAL')]) }).result, 'FAIL');
});
test('missing inventory cannot masquerade as a clean image', () => assert.throws(() => evaluateReports({ ...reports([]), backend: { SchemaVersion: 2, ArtifactType: 'container_image', Results: [{ Target: 'fixture' }] } })));
test('a malformed target cannot pass even with a package inventory', () => assert.throws(() => evaluateReports({ ...reports([]), backend: { SchemaVersion: 2, ArtifactType: 'container_image', Results: [{ Packages: [{ Name: 'fixture' }] }] } })));
test('a complete inventory with no vulnerabilities field is a valid clean result', () => {
  const clean = report([]); delete clean.Results[0].Vulnerabilities;
  assert.equal(evaluateReports({ backend: clean, frontend: clean, postgres: clean }).result, 'PASS');
});
