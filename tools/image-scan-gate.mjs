import { readFileSync } from 'node:fs';
import { resolve, join } from 'node:path';
import { pathToFileURL } from 'node:url';
const severities = ['UNKNOWN', 'LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];

/** No missing/invalid report can produce PASS, and unfixed critical CVEs are not exempt. */
export function evaluateReports(reports) {
  const images = {};
  for (const service of ['backend', 'frontend', 'postgres']) {
    const report = reports[service];
    if (report?.SchemaVersion !== 2 || report.ArtifactType !== 'container_image' || !Array.isArray(report.Results) || !report.Results.length) {
      throw new Error(`Missing or invalid Trivy report for ${service}`);
    }
    if (!report.Results.some(target => Array.isArray(target.Packages) && target.Packages.length > 0)) throw new Error(`No package inventory for ${service}`);
    const counts = Object.fromEntries(severities.map(value => [value, 0])); const critical = [];
    for (const target of report.Results) {
      if (typeof target.Target !== 'string' || !target.Target.trim()) throw new Error(`Invalid scan target for ${service}`);
      if (target.Vulnerabilities !== undefined && !Array.isArray(target.Vulnerabilities)) throw new Error(`Malformed vulnerabilities for ${service}`);
      for (const issue of target.Vulnerabilities || []) {
        if (!severities.includes(issue.Severity) || typeof issue.VulnerabilityID !== 'string' || typeof issue.PkgName !== 'string') throw new Error(`Malformed vulnerability for ${service}`);
        counts[issue.Severity]++;
        if (issue.Severity === 'CRITICAL') critical.push({ id: issue.VulnerabilityID, package: issue.PkgName,
          installed: issue.InstalledVersion, fixed: issue.FixedVersion || null, target: target.Target });
      }
    }
    images[service] = { counts, critical };
  }
  const blocked = Object.values(images).some(image => image.counts.CRITICAL > 0);
  return { result: blocked ? 'FAIL' : 'PASS', policy: 'Any CRITICAL finding blocks, fixed or unfixed. All other severities remain in reports.', images };
}

/** Active policy. Legacy evaluator above is retained only for historical VEX evidence/tests. */
export function evaluateReportsStrict(reports) {
  const raw = evaluateReports(reports);
  const totals = Object.values(raw.images).reduce((sum, image) => ({ high: sum.high + image.counts.HIGH,
    critical: sum.critical + image.counts.CRITICAL }), { high: 0, critical: 0 });
  return { ...raw, result: totals.high || totals.critical ? 'FAIL' : 'PASS', totals,
    policy: 'Every raw HIGH or CRITICAL finding blocks, fixed or unfixed. No VEX exceptions are consumed.' };
}

// Re-evaluates recorded results only; it does not refresh databases or replace a fresh scan.
if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  try {
    if (!process.argv[2]) throw new Error('Provide the recorded report directory');
    const reports = Object.fromEntries(['backend', 'frontend', 'postgres'].map(service => [service, JSON.parse(readFileSync(join(process.argv[2], `${service}.json`), 'utf8'))]));
    const gate = evaluateReportsStrict(reports); console.log(JSON.stringify({ result: gate.result, totals: gate.totals, counts: Object.fromEntries(Object.entries(gate.images).map(([service, image]) => [service, image.counts])) }));
    if (gate.result !== 'PASS') process.exitCode = 1;
  } catch { console.error('Recorded security reports are missing or invalid; gate is ERROR.'); process.exitCode = 1; }
}
