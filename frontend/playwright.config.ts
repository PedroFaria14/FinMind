import { defineConfig } from '@playwright/test';

const baseURL = process.env['LUMORA_E2E_BASE_URL'];
if (!baseURL || new URL(baseURL).hostname !== '127.0.0.1' || new URL(baseURL).protocol !== 'http:') throw new Error('Run npm run test:e2e to create the isolated Docker stack');
const channel = process.env['LUMORA_E2E_CHANNEL'];
if (channel && !['chrome', 'chromium'].includes(channel)) throw new Error('Unsupported E2E browser channel');

export default defineConfig({
  testDir: './e2e', testMatch: '**/*.e2e.ts', fullyParallel: false, workers: 1,
  forbidOnly: !!process.env['CI'], retries: 0, timeout: 60000, expect: { timeout: 12000 },
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL, browserName: 'chromium', channel: channel || 'chromium', headless: true, viewport: { width: 1440, height: 1000 },
    permissions: ['microphone'], trace: 'off', video: 'off', screenshot: 'only-on-failure',
    launchOptions: { args: ['--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream'] },
  },
});
