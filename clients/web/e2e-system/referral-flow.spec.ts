import { expect, test, type Page } from '@playwright/test'
import { fillKeycloakForm } from '../e2e/keycloak.ts'

// The whole referral flow with the real system: Keycloak and the directory (sign-in of four roles),
// MS-02 (facilities), MS-03 (commands, Kafka, the projector and the OpenSearch read model) and the
// web client. Nothing is faked. tests/system/run.sh gives the passwords of the synthetic users.

test.skip(Number(process.env.E2E_REFERRALS ?? '0') === 0, 'MS-02 and MS-03 are not in this branch yet')

const passwords = {
  physician01: process.env.E2E_PHYSICIAN_PASSWORD!,
  recvcoord01: process.env.E2E_RECEIVING_COORDINATOR_PASSWORD!,
  origcoord01: process.env.E2E_ORIGIN_COORDINATOR_PASSWORD!,
  patient01: process.env.E2E_PATIENT_PASSWORD!,
}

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
 *   server again.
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
    await page.getByRole('button', { name: /→/ }).first().click({ timeout: 3_000 })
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
})

test('a physician cannot send a referral to a facility without traumatology', async ({ page }) => {
  await signIn(page, 'physician01', 'My referrals')
  await page.getByRole('button', { name: 'New referral' }).click()
  // Clinic D has no traumatology and Health Center A is the origin: neither is offered
  const options = await page.getByLabel('Destination').locator('option').allTextContents()
  expect(options).toContain('Hospital B')
  expect(options).not.toContain('Clinic D')
  expect(options).not.toContain('Health Center A')
})
