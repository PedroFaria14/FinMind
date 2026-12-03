import { readFileSync, statSync } from 'node:fs';
import { isDeepStrictEqual } from 'node:util';
import { resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { loadVexDraft, validateVexDraft, sha256, verifyCurrentArtifact, EVIDENCE_PATH } from './validate-vex.mjs';
import { evaluateReports } from './image-scan-gate.mjs';

export const APPROVED_VEX_PATH = 'Docs/security/vex/approved/gosu-cve-2025-68121.openvex.json';
export const APPROVED_REVIEW_PATH = 'Docs/security/vex/approved/gosu-cve-2025-68121.review.json';
export const DECISION_PATH = 'Docs/security/vex/approved/gosu-cve-2025-68121.decision.json';
const ROOT = fileURLToPath(new URL('../', import.meta.url));
const APPROVAL_ID = 'urn:uuid:74ae7359-e99e-42b3-a784-f82ade1064fb';
const APPROVED_AT = '2026-12-02T21:55:46.565Z';
const CHECKSUM = /^sha256:[a-f0-9]{64}$/;
function check(condition, message) { if (!condition) throw new Error(message); }
function same(value, expected, label) { check(isDeepStrictEqual(value, expected), `Invalid or divergent ${label}`); }
function fields(value, expected, label) {
  check(value && typeof value === 'object' && !Array.isArray(value) && isDeepStrictEqual(Object.keys(value).sort(), [...expected].sort()), `Missing or unexpected ${label}`);
}
function parse(bytes) {
  check(Buffer.isBuffer(bytes) && bytes.length > 0 && bytes.length <= 262144, 'Invalid approval file size');
  const text = bytes.toString('utf8'); check(Buffer.from(text, 'utf8').equals(bytes), 'Invalid UTF-8 approval'); return JSON.parse(text);
}
function timestamp(value) { check(typeof value === 'string' && Number.isFinite(Date.parse(value)), 'Invalid scan timestamp'); return Date.parse(value); }
export const reportHash = report => sha256(Buffer.from(JSON.stringify(report)));
export function loadApprovedVex(root = ROOT) {
  function read(path) { const file = resolve(root, path); check(statSync(file).size <= 262144, 'Oversized approval file'); return readFileSync(file); }
  const documentBytes = read(APPROVED_VEX_PATH), decisionBytes = read(DECISION_PATH);
  return { baseline: loadVexDraft(root), document: parse(documentBytes), review: parse(read(APPROVED_REVIEW_PATH)), decision: parse(decisionBytes), documentBytes, decisionBytes };
}

/** Repository-controlled, unsigned approval. No claim of independent personal identity or vendor authority. */
export function validateApprovedVex(bundle, { now = new Date(), actualArtifact } = {}) {
  const { baseline, document, review, decision, documentBytes, decisionBytes } = bundle;
  validateVexDraft(baseline, { now, actualArtifact }); // Retains all scope, provenance and original-age checks.
  same(document, parse(documentBytes), 'approved document bytes'); same(decision, parse(decisionBytes), 'decision bytes');
  const expected = structuredClone(baseline.document);
  expected.author = 'Verificador'; expected.role = 'User-designated reviewer alias (unsigned project-local decision)'; expected.timestamp = APPROVED_AT; expected.version = 2;
  expected.statements[0].status = 'not_affected';
  expected.statements[0].status_notes = document.statements?.[0]?.status_notes;
  expected.statements[0].justification = 'vulnerable_code_not_present';
  expected.statements[0].impact_statement = document.statements?.[0]?.impact_statement;
  check(typeof expected.statements[0].status_notes === 'string' && expected.statements[0].status_notes.startsWith('Project-local approval recorded under the user-supplied alias Verificador.'), 'Missing approval limitations');
  check(typeof expected.statements[0].impact_statement === 'string' && expected.statements[0].impact_statement.includes('crypto/tls'), 'Missing scoped impact statement');
  same(document, expected, 'approved OpenVEX statement');
  fields(review, ['schemaVersion', 'documentId', 'documentVersion', 'documentPath', 'documentSha256', 'baselineDocumentSha256', 'evidencePath', 'evidenceSha256', 'decisionPath', 'decisionSha256', 'review', 'validity', 'scope'], 'approved review fields');
  same(review.schemaVersion, 1, 'approval schema'); same(review.documentId, baseline.document['@id'], 'approval document ID'); same(review.documentVersion, 2, 'approval version');
  same(review.documentPath, APPROVED_VEX_PATH, 'approved document path'); same(review.documentSha256, sha256(documentBytes), 'approved document integrity');
  same(review.baselineDocumentSha256, baseline.review.documentSha256, 'baseline integrity'); same(review.evidencePath, EVIDENCE_PATH, 'evidence path');
  same(review.evidenceSha256, baseline.review.evidenceSha256, 'evidence integrity'); same(review.decisionPath, DECISION_PATH, 'decision path'); same(review.decisionSha256, sha256(decisionBytes), 'decision integrity');
  same(review.scope, baseline.review.scope, 'approved scope'); same(review.validity, baseline.review.validity, 'unextended validity');
  same(review.review, { status: 'approved', reviewer: 'Verificador', reviewedAt: APPROVED_AT, approvalReference: APPROVAL_ID, signature: null, gateUseApproved: true }, 'explicit approval record');
  check(timestamp(baseline.document.timestamp) <= timestamp(APPROVED_AT) && timestamp(APPROVED_AT) <= now.getTime(), 'Future or backdated approval');
  same(decision, { schemaVersion: 1, id: APPROVAL_ID, recordedAt: APPROVED_AT, decision: 'approve-scoped-not-affected-classification', reviewerAlias: 'Verificador',
    origin: 'User authorization in this assistant interaction', authorizationMessages: [
      { text: 'Pode fazer', context: 'Authorization for the proposed scoped VEX gate integration' },
      { text: 'Coloque Verificador', context: 'Reviewer alias supplied by the requesting user' },
    ], identityIndependentlyVerified: false, signature: null, vendorAttestation: false, scope: baseline.review.scope,
    evidenceSha256: baseline.review.evidenceSha256, expiresAt: baseline.review.validity.expiresAt, constraints: [
      'Preserve the draft and all raw Trivy vulnerability findings.',
      'Verify the actual binary hash and scan subject before each classification.',
      'Do not classify any other CVE, package, binary path, image digest or architecture.',
      'Do not extend the original evidence lifetime or waive the Spring findings.',
      'Repository-controlled unsigned decision record, not cryptographic proof of reviewer identity.',
    ] }, 'approval provenance');
  return { result: 'VALID_LOCAL_APPROVAL', documentId: document['@id'], version: 2, reviewerAlias: 'Verificador', signatureVerified: false,
    expiresAt: review.validity.expiresAt, eligibleForClassification: actualArtifact !== undefined, scope: review.scope };
}

/** Full raw results stay intact. Only the exact, live-verified gosu finding may be classified. */
export function evaluateReportsWithVex(reports, { approval, context, now = new Date() } = {}) {
  const raw = evaluateReports(reports);
  check(context?.schemaVersion === 1, 'Missing verified scan context');
  const allowed = validateApprovedVex(approval, { now, actualArtifact: context.postgres?.subject });
  check(allowed.eligibleForClassification, 'A live verified artifact is required');
  const start = timestamp(context.startedAt), verified = timestamp(context.verifiedAt), current = now.getTime();
  check(start >= timestamp(APPROVED_AT) && start <= verified && verified <= current && current - verified <= 300000 && current - start <= 7200000, 'Stale or invalid scan verification');
  fields(context.reportJsonSha256, ['backend', 'frontend', 'postgres'], 'report bindings');
  for (const service of ['backend', 'frontend', 'postgres']) {
    same(context.reportJsonSha256[service], reportHash(reports[service]), 'report JSON integrity');
    const created = timestamp(reports[service].CreatedAt);
    check(created >= start - 120000 && created <= verified + 120000 && created <= current + 120000, 'Report is outside this scan window');
  }
  const subject = context.postgres, metadata = reports.postgres.Metadata;
  check(typeof subject.imageId === 'string' && CHECKSUM.test(subject.imageId), 'Missing immutable input image ID');
  check(Array.isArray(subject.repoDigests) && subject.repoDigests.some(value => typeof value === 'string' && value.endsWith('@' + allowed.scope.imageDigest)), 'Missing pinned image provenance');
  check(Array.isArray(subject.rootFsDiffIds) && subject.rootFsDiffIds.length > 0 && subject.rootFsDiffIds.every(value => CHECKSUM.test(value)), 'Missing image layer identity');
  same(metadata?.DiffIDs, subject.rootFsDiffIds, 'report and actual image layers');
  same(metadata?.ImageConfig?.architecture, allowed.scope.architecture, 'report architecture'); same(metadata?.ImageConfig?.os, allowed.scope.os, 'report OS');
  const images = {}; let totalClassified = 0;
  for (const service of ['backend', 'frontend', 'postgres']) {
    const notAffected = [], effectiveCritical = [];
    for (const target of reports[service].Results) for (const issue of target.Vulnerabilities || []) {
      if (issue.Severity !== 'CRITICAL') continue;
      const covered = service === 'postgres' && target.Target === allowed.scope.binaryPath.slice(1) && target.Type === 'gobinary' && target.Class === 'lang-pkgs'
        && issue.VulnerabilityID === allowed.scope.cve && issue.PkgName === 'stdlib' && issue.InstalledVersion === 'v1.24.6'
        && issue.PkgID === 'stdlib@v1.24.6' && issue.PkgIdentifier?.PURL === 'pkg:golang/stdlib@v1.24.6'
        && Array.isArray(issue.VendorIDs) && issue.VendorIDs.includes(allowed.scope.goAdvisory) && issue.DataSource?.ID === 'govulndb'
        && subject.rootFsDiffIds.includes(issue.Layer?.DiffID);
      if (covered) notAffected.push({ disposition: 'not_affected', justification: 'vulnerable_code_not_present', vexDocumentId: allowed.documentId,
        vexVersion: allowed.version, reviewerAlias: allowed.reviewerAlias, expiresAt: allowed.expiresAt, target: target.Target, rawFinding: structuredClone(issue) });
      else effectiveCritical.push({ id: issue.VulnerabilityID, package: issue.PkgName, installed: issue.InstalledVersion, fixed: issue.FixedVersion || null, target: target.Target });
    }
    check(notAffected.length <= 1, 'Ambiguous duplicate gosu findings cannot be waived'); totalClassified += notAffected.length;
    images[service] = { ...raw.images[service], effectiveCounts: { ...raw.images[service].counts, CRITICAL: effectiveCritical.length }, effectiveCritical, notAffected };
  }
  const rawCritical = Object.values(raw.images).reduce((total, image) => total + image.counts.CRITICAL, 0), effectiveCritical = rawCritical - totalClassified;
  return { result: effectiveCritical > 0 ? 'FAIL' : 'PASS', rawResult: raw.result,
    policy: 'All critical findings block except the exact valid, explicitly approved, live-verified gosu non-applicability decision. Raw findings are retained.',
    images, totals: { rawCritical, notAffected: totalClassified, effectiveCritical }, vexApproval: allowed };
}
if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  try {
    const flags = process.argv.slice(2); check(flags.every(value => value === '--verify-artifact'), 'Unsupported approval validator argument');
    const approval = loadApprovedVex(); validateApprovedVex(approval);
    console.log(JSON.stringify(validateApprovedVex(approval, flags.includes('--verify-artifact') ? { actualArtifact: verifyCurrentArtifact() } : {})));
  } catch (error) { console.error(JSON.stringify({ result: 'INVALID_LOCAL_APPROVAL', error: error.message })); process.exitCode = 1; }
}
