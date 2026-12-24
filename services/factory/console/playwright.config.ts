import { defineConfig } from '@playwright/test';

// The browser tests run against a deployed factory with its own single sign-on provider
// (scripts/test-deployed.py), in the installed Chrome: no browser is downloaded.
export default defineConfig({
  testDir: 'e2e',
  outputDir: 'test-results',
  timeout: 120_000,
  workers: 1,
  retries: 0,
  use: {
    baseURL: process.env['CONSOLE_E2E_URL'] ?? 'http://localhost:18100',
    channel: 'chrome',
  },
});
