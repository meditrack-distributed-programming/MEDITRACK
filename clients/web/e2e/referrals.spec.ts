import { expect, test, type Page } from '@playwright/test'
import { expectAccessible, expectNoSidewaysScroll } from './accessibility.ts'

// The referral screens of a physician, answered by the test itself: the whole flow with the real
// services is in e2e-system. Here the page is checked for accessibility and for fitting the window.

test.use({ contextOptions: { reducedMotion: 'reduce' } })

const encode = (value: object) => Buffer.from(JSON.stringify(value)).toString('base64url')
const token = `${encode({ alg: 'RS256' })}.${encode({
  sub: 'account-2',
  roles: ['ORIGINATING_PHYSICIAN'],
  name: 'Carlos Andrade',
  facility_id: 'center-a',
})}.signature`

const referral = {
  id: '3f6b1c1e-5b0e-4a8e-9d6e-0f6b2a7d9c11',
  patientId: 'PAT-SYN-0001',
  originFacilityId: 'center-a',
  destinationFacilityId: 'hospital-b',
  referralType: 'INTERNAL',
  summary: 'Suspected fracture of the left tibia',
  status: 'RETURNED',
  version: 1,
  physicianSubject: 'account-2',
  submittedAt: '2026-12-13T10:00:00Z',
  updatedAt: '2026-12-13T12:00:00Z',
  receiptDeadline: '2026-12-14T10:00:00Z',
}

const entry = (action: string, actorRole: string, facilityId: string, occurredAt: string, reason?: string) => ({
  action,
  toStatus: action,
  version: 1,
  actorSubject: 'x',
  actorRole,
  facilityId,
  occurredAt,
  ...(reason && { reason }),
})

const detail = {
  ...referral,
  history: [
    entry('SUBMITTED', 'ORIGINATING_PHYSICIAN', 'center-a', '2026-12-13T10:00:00Z'),
    entry('RETURNED', 'RECEIVING_COORDINATOR', 'hospital-b', '2026-12-13T12:00:00Z', 'The authorization code is missing the year'),
  ],
}

const activeFacilities = [
  { id: 'center-a', name: 'Center A', networkId: 'network-north', careLevel: 'PRIMARY', traumatologyEnabled: false, active: true },
  { id: 'hospital-b', name: 'Hospital B', networkId: 'network-north', careLevel: 'SECONDARY', traumatologyEnabled: true, active: true },
]

async function signInAsPhysician(page: Page) {
  await page.route('**/api/v1/auth/login', (route) =>
    route.fulfill({ status: 200, json: { access_token: token, token_type: 'Bearer', expires_in: 900 } }))
  await page.route('**/api/v1/facilities**', (route) =>
    route.fulfill({ status: 200, json: { items: route.request().url().includes('active=true') ? activeFacilities : [] } }))
  await page.route('**/api/v1/referrals/search**', (route) =>
    route.fulfill({ status: 200, json: { items: [referral], page: 0, size: 20, totalItems: 1 } }))
  await page.route(`**/api/v1/referrals/${referral.id}`, (route) => route.fulfill({ status: 200, json: detail }))

  await page.goto('/')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByLabel('Username').fill('physician01')
  await page.getByLabel('Password', { exact: true }).fill('Synthetic-Pass-2026')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: 'My referrals' })).toBeVisible()
}

test('the list of a physician, with the search bar, is accessible and fits the window', async ({ page }) => {
  await signInAsPhysician(page)
  await expect(page.getByRole('button', { name: /PAT-SYN-0001 → Hospital B/ })).toBeVisible()
  await expect(page.getByLabel('Search referrals')).toBeVisible()
  await expectAccessible(page)
  await expectNoSidewaysScroll(page)
})

test('the detail with its timeline and the resubmit form are accessible', async ({ page }) => {
  await signInAsPhysician(page)
  await page.getByRole('button', { name: /PAT-SYN-0001 → Hospital B/ }).click()
  await expect(page.getByRole('heading', { level: 2, name: 'Center A → Hospital B' })).toBeVisible()
  await expect(page.getByText('Reason: The authorization code is missing the year')).toBeVisible()
  await page.getByRole('button', { name: 'Correct and resubmit' }).click()
  await expect(page.getByLabel('Authorization code')).toBeVisible()
  await expectAccessible(page)
  await expectNoSidewaysScroll(page)
})

test('the form to send a referral says what is missing and is accessible', async ({ page }) => {
  await signInAsPhysician(page)
  await page.getByRole('button', { name: 'New referral' }).click()
  await expect(page.getByRole('heading', { level: 2, name: 'New referral' })).toBeVisible()
  await page.getByRole('button', { name: 'Send referral' }).click()
  await expect(page.getByText('This field is required').first()).toBeVisible()
  await expectAccessible(page)
  await expectNoSidewaysScroll(page)
})
