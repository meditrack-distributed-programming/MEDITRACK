import { expect, test, type Page } from '@playwright/test'
import { expectAccessible, expectNoSidewaysScroll } from './accessibility.ts'

// The facility screens of the administrator, answered by the test itself: the whole flow with the
// real MS-02 is in e2e-system. Here the pages are checked for accessibility and for fitting the window,
// on a computer and on a phone.

test.use({ contextOptions: { reducedMotion: 'reduce' } })

const encode = (value: object) => Buffer.from(JSON.stringify(value)).toString('base64url')
const token = `${encode({ alg: 'RS256' })}.${encode({ sub: 'account-9', roles: ['ADMIN'], name: 'Sofia Arevalo' })}.signature`

const catalog = [
  { id: 'center-a', name: 'Health Center A', networkId: 'network-north', careLevel: 'PRIMARY', traumatologyEnabled: false, active: true },
  { id: 'hospital-b', name: 'Hospital B', networkId: 'network-north', careLevel: 'SECONDARY', traumatologyEnabled: true, active: true },
]

async function openFacilitiesAsAdmin(page: Page) {
  await page.route('**/api/v1/auth/login', (route) =>
    route.fulfill({ status: 200, json: { access_token: token, token_type: 'Bearer', expires_in: 900 } }))
  await page.route('**/api/v1/notifications**', (route) => route.fulfill({ status: 200, json: { items: [] } }))
  await page.route('**/api/v1/facilities**', (route) =>
    route.fulfill({ status: 200, json: { items: route.request().url().includes('active=true') ? catalog : [] } }))

  await page.goto('/')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByLabel('Username').fill('mtadmin01')
  await page.getByLabel('Password', { exact: true }).fill('Synthetic-Pass-2026')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Inbox' })).toBeVisible()
  // On a phone the menu is behind its button
  const menu = page.getByRole('button', { name: 'Menu' })
  if (await menu.isVisible()) await menu.click()
  await page.getByRole('button', { name: 'Facilities' }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Facilities' })).toBeVisible()
}

test('the catalog with its filters is accessible and fits the window', async ({ page }) => {
  await openFacilitiesAsAdmin(page)
  await expect(page.getByRole('button', { name: /Hospital B/ })).toBeVisible()
  await expectAccessible(page)
  await expectNoSidewaysScroll(page)
})

test('the detail with the confirmation to deactivate is accessible', async ({ page }) => {
  await openFacilitiesAsAdmin(page)
  await page.getByRole('button', { name: /Hospital B/ }).click()
  await page.getByRole('button', { name: 'Deactivate' }).click()
  await expect(page.getByRole('heading', { name: 'Deactivate Hospital B?' })).toBeVisible()
  await expectAccessible(page)
  await expectNoSidewaysScroll(page)
})

test('the form of a new facility says what is missing and is accessible', async ({ page }) => {
  await openFacilitiesAsAdmin(page)
  await page.getByRole('button', { name: 'New facility' }).click()
  await page.getByRole('button', { name: 'Create facility' }).click()
  await expect(page.getByText('This field is required').first()).toBeVisible()
  await expectAccessible(page)
  await expectNoSidewaysScroll(page)
})
