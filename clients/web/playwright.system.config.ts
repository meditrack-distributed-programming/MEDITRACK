import { defineConfig, devices } from '@playwright/test'

// End-to-end tests: whole business flows through the real system (Keycloak, the directory, the four
// services, Kafka, OpenSearch and the databases) started by tests/system/run.sh. Nothing is faked.
export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  // One browser: the flows write to the same databases
  workers: 1,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: { ...devices['Desktop Chrome'], baseURL: 'http://localhost:18080', trace: 'retain-on-failure' },
})
