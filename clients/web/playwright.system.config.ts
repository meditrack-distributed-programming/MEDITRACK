import { defineConfig, devices } from '@playwright/test'

// End-to-end tests against the real system (MS-01, MS-06, databases and directory) started by
// tests/system/run.sh. Nothing is faked: if a service breaks, these tests fail.
export default defineConfig({
  testDir: './e2e-system',
  timeout: 60_000,
  // One browser: the flows write to the same databases
  workers: 1,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: { ...devices['Desktop Chrome'], baseURL: 'http://localhost:18080', trace: 'retain-on-failure' },
})
