import { spawnSync } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../', import.meta.url)), frontend = fileURLToPath(new URL('../frontend/', import.meta.url));
const project = `lumora-e2e-${process.pid}-${randomBytes(4).toString('hex')}`;
const password = randomBytes(24).toString('hex'), jwt = randomBytes(48).toString('base64');
const env = { ...process.env, POSTGRES_DB: 'lumora', POSTGRES_USER: 'lumora', POSTGRES_PASSWORD: password, JWT_SECRET_BASE64: jwt,
  WEB_PORT: '0', LUMORA_ASSISTANT_MODE: 'MOCK', GEMINI_API_KEY: '', OPENAI_API_KEY: '', OPENAI_MODEL: '', OPENAI_TRANSCRIPTION_MODEL: '', OPENAI_SPEECH_MODEL: '', OPENAI_SPEECH_VOICE: '' };
const args = ['compose', '-p', project, '-f', 'compose.app.yaml']; let started = false, failed = false;
function compose(command) {
  const result = spawnSync('docker', [...args, ...command], { cwd: root, env, encoding: 'utf8', windowsHide: true, timeout: 900000, maxBuffer: 64 * 1024 * 1024 });
  if (result.error || result.status !== 0) {
    const message = (result.stderr || '').replaceAll(password, '[redacted]').replaceAll(jwt, '[redacted]');
    process.stderr.write(message); throw new Error('E2E Docker operation failed');
  }
  return result.stdout.trim();
}
try {
  console.log('E2E: building and starting an isolated MOCK stack.'); compose(['build', '--quiet']);
  started = true; compose(['up', '-d', '--wait', '--wait-timeout', '180']);
  const address = compose(['port', 'frontend', '8080']);
  if (!/^127\.0\.0\.1:\d+$/.test(address)) throw new Error('E2E requires a loopback-only frontend');
  const cli = fileURLToPath(new URL('../frontend/node_modules/@playwright/test/cli.js', import.meta.url));
  const result = spawnSync(process.execPath, [cli, 'test', '--config=playwright.config.ts'], {
    cwd: frontend, env: { ...env, LUMORA_E2E_BASE_URL: `http://${address}` }, stdio: 'inherit', windowsHide: true, timeout: 600000,
  });
  if (result.error || result.status !== 0) throw new Error('Playwright E2E failed; see the local test report');
} catch (error) { failed = true; console.error(error.message); }
finally {
  if (started) { try { compose(['down', '--volumes', '--remove-orphans']); } catch { failed = true; console.error('E2E cleanup failed for its isolated project.'); } }
}
if (failed) process.exitCode = 1;
