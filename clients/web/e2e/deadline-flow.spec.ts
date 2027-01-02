import { expect, test, type Page } from '@playwright/test'
import { fillKeycloakForm } from '../ui/keycloak.ts'

// The whole deadline flow with the real system: a physician sends a referral (MS-03) and nobody at
// the destination confirms the receipt. MS-05 reads the events of MS-03 from Kafka, sees the
// deadline pass (one minute in tests/system/run.sh) and publishes DeadlineExceeded; n8n reads it,
// puts one delivery job in RabbitMQ and creates the notice of the physician in MS-06; the receiving
// coordinator sees the referral as overdue in the list of MS-05; MS-09 stores the alert in the
// audit trail. Nothing is faked.

test.skip(Number(process.env.E2E_NOTICES ?? '0') === 0, 'MS-05 and the notices of n8n are not in this branch yet')

const passwords = {
  physician01: process.env.E2E_PHYSICIAN_PASSWORD!,
  recvcoord01: process.env.E2E_RECEIVING_COORDINATOR_PASSWORD!,
  auditor01: process.env.E2E_AUDITOR_PASSWORD!,
}

const overdueTitle = 'Referral not received in time'

async function signIn(page: Page, username: keyof typeof passwords, firstHeading: string) {
  await page.goto('/')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByRole('button', { name: 'Sign in' }).click()
  await fillKeycloakForm(page, username, passwords[username])
  await expect(page.getByRole('heading', { level: 1, name: firstHeading })).toBeVisible()
}

async function signOut(page: Page) {
  await page.getByRole('button', { name: 'Sign out' }).click()
  await page.getByRole('alertdialog').getByRole('button', { name: 'Sign out' }).click()
  await expect(page.getByRole('heading', { name: 'Track medical referrals with confidence' })).toBeVisible()
}

/** Opens the inbox again, so it asks MS-06 for the latest notices. */
async function openInbox(page: Page) {
  await page.reload()
  await expect(page.getByRole('heading', { level: 1, name: 'My referrals' })).toBeVisible()
  await page.getByRole('complementary', { name: 'Main navigation' }).getByRole('button', { name: 'Inbox' }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Inbox' })).toBeVisible()
}

test('a referral nobody receives in time warns its physician once, shows as overdue to the destination and stays in the audit trail', async ({ page }) => {
  // One minute of deadline, the check of MS-05 every 5 s, then Kafka, n8n, RabbitMQ and MS-06
  test.setTimeout(300_000)
  const summary = `Deadline test, suspected fracture ${Date.now()}`

  // 1. The physician sends a referral to Hospital B; nobody there confirms the receipt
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
  // The notices name the referral by the first 8 characters of its id
  const shortId = id.slice(0, 8)
  const overdueNotice = page.getByRole('button', { name: new RegExp(`${overdueTitle}.*${shortId}`) })

  // 2. After the deadline the notice arrives in the inbox of the physician
  await expect(async () => {
    await openInbox(page)
    await expect(overdueNotice).toBeVisible({ timeout: 3_000 })
  }).toPass({ timeout: 240_000, intervals: [5_000] })
  await overdueNotice.click()
  await expect(page.getByRole('heading', { level: 2, name: overdueTitle })).toBeVisible()
  await expect(page.locator('.detail-message')).toContainText(`Hospital B has not received your referral ${shortId}`)
  // The notice has no clinical data
  await expect(page.getByText(summary)).toHaveCount(0)

  // 3. Only once: the check of MS-05 ran several times more meanwhile, and the alert is not repeated
  await page.waitForTimeout(15_000)
  await openInbox(page)
  await expect(overdueNotice).toHaveCount(1)
  await signOut(page)

  // 4. The receiving coordinator of Hospital B finds it in their list of MS-05, marked overdue
  await signIn(page, 'recvcoord01', 'Incoming referrals')
  await page.getByRole('complementary', { name: 'Main navigation' }).getByRole('button', { name: 'Pending and overdue' }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Pending and overdue' })).toBeVisible()
  const line = page.getByRole('row').filter({ hasText: shortId })
  await expect(line).toHaveCount(1)
  await expect(line).toContainText('Waiting for receipt')
  await expect(line).toContainText('Overdue')
  // Ids and times only: the list has no clinical data
  await expect(page.getByText(summary)).toHaveCount(0)
  await signOut(page)

  // 5. The auditor sees the referral sent by the physician and the alert raised by the system
  await signIn(page, 'auditor01', 'Audit trail')
  await expect(async () => {
    await page.getByLabel('Referral id').fill(id)
    await page.getByRole('button', { name: 'Search', exact: true }).click()
    // The header, the submission and the alert
    await expect(page.getByRole('row')).toHaveCount(3, { timeout: 3_000 })
  }).toPass({ timeout: 60_000 })
  const rows = page.getByRole('row')
  await expect(rows.nth(1)).toContainText('Referral submitted')
  await expect(rows.nth(1)).toContainText('Originating physician')
  await expect(rows.nth(2)).toContainText('Deadline exceeded')
  await expect(rows.nth(2)).toContainText('System')
  await expect(page.getByText(summary)).toHaveCount(0)
})
