import { expect, test, type Page } from '@playwright/test'
import { fillKeycloakForm } from '../ui/keycloak.ts'

// The whole referral flow with the real system: Keycloak and the directory (sign-in of four roles,
// and of an auditor when MS-09 is in the branch), MS-02 (facilities), MS-03 (commands, Kafka, the
// projector and the OpenSearch read model), MS-09 (the audit trail fed by the same events) and the
// web client. Nothing is faked. tests/system/run.sh gives the passwords of the synthetic users.

test.skip(Number(process.env.E2E_REFERRALS ?? '0') === 0, 'MS-02 and MS-03 are not in this branch yet')

const passwords = {
  physician01: process.env.E2E_PHYSICIAN_PASSWORD!,
  recvcoord01: process.env.E2E_RECEIVING_COORDINATOR_PASSWORD!,
  origcoord01: process.env.E2E_ORIGIN_COORDINATOR_PASSWORD!,
  patient01: process.env.E2E_PATIENT_PASSWORD!,
  auditor01: process.env.E2E_AUDITOR_PASSWORD!,
}

const auditInBranch = Number(process.env.E2E_AUDIT ?? '0') > 0

async function signIn(page: Page, username: keyof typeof passwords, firstHeading: string) {
  await page.goto('/')
  await page.getByRole('button', { name: 'Sign in' }).click()
  // The web client sends the person to the sign-in page of Keycloak, which checks the directory
  await page.getByRole('button', { name: 'Sign in' }).click()
  await fillKeycloakForm(page, username, passwords[username])
  await expect(page.getByRole('heading', { level: 1, name: firstHeading })).toBeVisible()
}

async function signOut(page: Page) {
  await page.getByRole('button', { name: 'Sign out' }).click()
  await page.getByRole('alertdialog').getByRole('button', { name: 'Sign out' }).click()
  // Keycloak closes its session too and sends the person back to the home screen
  await expect(page.getByRole('heading', { name: 'Track medical referrals with confidence' })).toBeVisible()
}

/** The search bar waits this long after the last key before it asks the server (useDebounced) */
const SEARCH_DEBOUNCE_MS = 300

/**
 * The status badge of the open referral. It is read inside the detail card because the Status
 * filter above the list has hidden options with the same words ("Submitted", "Closed"...), and
 * only the badge, because the timeline below repeats the names of the actions.
 */
function statusInDetail(page: Page, status: string) {
  return page.getByRole('article').locator('.status').filter({ hasText: new RegExp(`^${status}$`) })
}

/**
 * Finds a referral with the search bar and opens it once the read model shows it in the status
 * the test expects. The read model (Kafka, projector, OpenSearch) catches up a moment after a
 * command, so the whole search is repeated until it does. Each attempt:
 * - closes a detail that is already open, because an open detail is not asked for again and would
 *   keep showing the old state;
 * - clears the bar and waits for the debounce, so the text really changes and the list asks the
 *   server again;
 * - waits for the debounce again after typing the id, and checks that the open detail is this
 *   referral (#short id): other tests leave referrals in the same status at the same facility,
 *   and before the search answers the list still shows all of them.
 */
async function openReferral(page: Page, id: string, status: string) {
  await expect(async () => {
    const closeDetail = page.getByRole('article').getByRole('button', { name: 'Close', exact: true })
    if ((await closeDetail.count()) > 0) {
      await closeDetail.click()
    }
    await page.getByLabel('Search referrals').fill('')
    await page.waitForTimeout(SEARCH_DEBOUNCE_MS + 200)
    await page.getByLabel('Search referrals').fill(id)
    await page.waitForTimeout(SEARCH_DEBOUNCE_MS + 200)
    await page.getByRole('button', { name: /→/ }).first().click({ timeout: 3_000 })
    await expect(page.getByRole('article')).toContainText(`#${id.slice(0, 8)}`, { timeout: 3_000 })
    await expect(statusInDetail(page, status)).toBeVisible({ timeout: 3_000 })
  }).toPass({ timeout: 60_000 })
  await expect(page.getByRole('heading', { level: 2 })).toContainText('→')
}

test('a referral goes from the physician to the receiving coordinator, the origin and the patient', async ({ page }) => {
  // Four people, four sign-ins and a wait for the read model after each command: more than the 60 s
  // of the other tests
  test.setTimeout(180_000)
  const summary = `Suspected fracture of the left tibia ${Date.now()}`

  // 1. The physician sends it to Hospital B (same network, so no authorization code)
  await signIn(page, 'physician01', 'My referrals')
  await page.getByRole('button', { name: 'New referral' }).click()
  // MS-02 offers only facilities that can take the case: Clinic D has no traumatology and Health
  // Center A is the origin, so neither is a destination
  const destinations = await page.getByLabel('Destination').locator('option').allTextContents()
  expect(destinations).toContain('Hospital B')
  expect(destinations).not.toContain('Clinic D')
  expect(destinations).not.toContain('Health Center A')
  await page.getByLabel('Patient code').fill('PAT-SYN-0001')
  await page.getByLabel('Destination').selectOption({ label: 'Hospital B' })
  await page.getByLabel('Summary').fill(summary)
  const created = page.waitForResponse((answer) => answer.request().method() === 'POST' && answer.url().endsWith('/api/v1/referrals'))
  await page.getByRole('button', { name: 'Send referral' }).click()
  const response = await created
  expect(response.status()).toBe(201)
  const id = (await response.json()).id as string
  // The answer of the command already shows the new referral, before the read model has it
  await expect(page.getByRole('heading', { level: 2, name: 'Health Center A → Hospital B' })).toBeVisible()
  await expect(page.getByText(summary)).toBeVisible()
  // The same physician finds it with the search bar once the projector has it
  await openReferral(page, id, 'Submitted')
  await expect(statusInDetail(page, 'Submitted')).toBeVisible()
  await signOut(page)

  // 2. The receiving coordinator of Hospital B confirms receipt and accepts it
  await signIn(page, 'recvcoord01', 'Incoming referrals')
  await openReferral(page, id, 'Submitted')
  await page.getByRole('button', { name: 'Confirm receipt' }).click()
  await expect(page.getByRole('button', { name: 'Accept', exact: true })).toBeVisible()
  await page.getByRole('button', { name: 'Accept', exact: true }).click()
  await expect(statusInDetail(page, 'Accepted')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Accept', exact: true })).toHaveCount(0)
  await signOut(page)

  // 3. The coordinator of the origin closes it
  await signIn(page, 'origcoord01', 'Referrals of my facility')
  await openReferral(page, id, 'Accepted')
  await page.getByRole('button', { name: 'Close referral' }).click()
  await expect(statusInDetail(page, 'Closed')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Close referral' })).toHaveCount(0)
  await signOut(page)

  // 4. The patient sees it closed, with its timeline and without the summary
  await signIn(page, 'patient01', 'My referrals')
  await openReferral(page, id, 'Closed')
  await expect(statusInDetail(page, 'Closed')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Timeline' })).toBeVisible()
  await expect(page.getByText(summary)).toHaveCount(0)
  if (!auditInBranch) return
  await signOut(page)

  // 5. An auditor reads in MS-09 who did each step, oldest first, without the summary. MS-09 reads
  // the events from Kafka a moment after each command, so the search is repeated until all arrived.
  // The deadline of the test system is one minute: on a slow run MS-05 may also raise an alert
  // before the receipt, which is right and has its own test (deadline-flow), so it is left out here
  await signIn(page, 'auditor01', 'Audit trail')
  const rows = page.getByRole('row').filter({ hasNotText: 'Deadline exceeded' })
  await expect(async () => {
    await page.getByLabel('Referral id').fill(id)
    await page.getByRole('button', { name: 'Search', exact: true }).click()
    // The header and the four steps
    await expect(rows).toHaveCount(5, { timeout: 3_000 })
  }).toPass({ timeout: 60_000 })
  const steps = [
    ['Referral submitted', 'Originating physician'],
    ['Receipt confirmed', 'Receiving coordinator'],
    ['Referral accepted', 'Receiving coordinator'],
    ['Referral closed', 'Originating coordinator'],
  ]
  for (const [index, [action, role]] of steps.entries()) {
    await expect(rows.nth(index + 1)).toContainText(action)
    await expect(rows.nth(index + 1)).toContainText(role)
  }
  await expect(page.getByText(summary)).toHaveCount(0)
})
