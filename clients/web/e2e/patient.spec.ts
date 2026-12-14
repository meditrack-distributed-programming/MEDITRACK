import { expect, test, type Page } from '@playwright/test'

const welcome = {
  id: '01a22efa-2956-7730-bfa5-4b5adfaccffb',
  type: 'WELCOME',
  title: 'Welcome to MediTrack',
  message: 'Your account is active. You can now sign in.',
  created_at: '2026-12-01T00:21:16.246Z',
  read_at: null as string | null,
}

const encode = (value: object) => Buffer.from(JSON.stringify(value)).toString('base64url')
const token = `${encode({ alg: 'RS256' })}.${encode({ sub: 'account-1', roles: ['PATIENT'], name: 'Ana Torres', patient_id: 'PAT-SYN-0001' })}.signature`

const referral = {
  id: '3f6b1c1e-5b0e-4a8e-9d6e-0f6b2a7d9c11',
  patientId: 'PAT-SYN-0001',
  originFacilityId: 'center-a',
  destinationFacilityId: 'hospital-b',
  referralType: 'INTERNAL',
  status: 'RECEIVED',
  version: 1,
  physicianSubject: 'physician-1',
  submittedAt: '2026-12-13T10:00:00Z',
  updatedAt: '2026-12-13T11:00:00Z',
  receiptDeadline: '2026-12-14T10:00:00Z',
}

/** Answers MS-01, MS-02, MS-03 and MS-06 like the real services do for a synthetic patient. */
async function fakeServices(page: Page) {
  const calls: string[] = []
  let read = false
  await page.route('**/api/v1/auth/register', async (route) => {
    calls.push('register')
    await route.fulfill({ status: 201, json: { username: 'paciente9', status: 'PENDING_VERIFICATION' } })
  })
  await page.route('**/api/v1/auth/login', async (route) => {
    const { password } = route.request().postDataJSON()
    calls.push('login')
    if (password !== 'Synthetic-Pass-2026') {
      await route.fulfill({ status: 401, json: { status: 401, detail: 'Invalid credentials' } })
      return
    }
    await route.fulfill({ status: 200, json: { access_token: token, token_type: 'Bearer', expires_in: 900 } })
  })
  await page.route('**/api/v1/facilities**', async (route) => {
    const active = route.request().url().includes('active=true')
    await route.fulfill({
      status: 200,
      json: { items: active ? [{ id: 'hospital-b', name: 'Hospital B', networkId: 'network-north', careLevel: 'SECONDARY', traumatologyEnabled: true, active: true }] : [] },
    })
  })
  await page.route('**/api/v1/referrals/search**', async (route) => {
    await route.fulfill({ status: 200, json: { items: [referral], page: 0, size: 20, totalItems: 1 } })
  })
  await page.route('**/api/v1/notifications**', async (route) => {
    const request = route.request()
    expect(request.headers().authorization).toBe(`Bearer ${token}`)
    if (request.method() === 'PATCH') {
      read = true
      calls.push('read')
      await route.fulfill({ status: 200, json: { ...welcome, read_at: '2026-12-01T00:30:00Z' } })
      return
    }
    calls.push('list')
    await route.fulfill({
      status: 200,
      json: { items: [{ ...welcome, read_at: read ? '2026-12-01T00:30:00Z' : null }], next_cursor: null },
    })
  })
  return calls
}

test('a patient registers, signs in and reads the welcome notice', async ({ page }) => {
  const calls = await fakeServices(page)
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'Track medical referrals with confidence' })).toBeVisible()

  await page.getByRole('button', { name: 'Create patient account' }).click()
  await page.getByLabel('Given name').fill('Ana')
  await page.getByLabel('Surname').fill('Torres')
  await page.getByLabel('Username').fill('Paciente9')
  await page.getByLabel('Email').fill('someone+paciente9@example.com')
  await page.getByLabel('Password', { exact: true }).fill('Synthetic-Pass-2026')
  await page.getByLabel('Confirm password').fill('Synthetic-Pass-2026')
  await page.getByRole('button', { name: 'Create account' }).click()
  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible()
  await expect(page.getByText('someone+paciente9@example.com')).toBeVisible()

  await page.getByRole('button', { name: 'Go to sign in' }).click()
  await page.getByLabel('Username').fill('paciente9')
  await page.getByLabel('Password', { exact: true }).fill('wrong-password')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('alert')).toHaveText(/Invalid credentials/)

  await page.getByLabel('Password', { exact: true }).fill('Synthetic-Pass-2026')
  await page.getByRole('button', { name: 'Sign in' }).click()
  // A patient opens on the referrals; the notices are one click away in the menu
  await expect(page.getByRole('heading', { name: 'My referrals' })).toBeVisible()
  await expect(page.getByRole('button', { name: /center-a → Hospital B|Hospital B/ })).toBeVisible()
  const navigation = page.getByRole('button', { name: 'Menu' })
  if (await navigation.isVisible()) await navigation.click()
  await page.getByRole('complementary', { name: 'Main navigation' }).getByRole('button', { name: 'Inbox' }).click()
  await expect(page.getByRole('heading', { name: 'Inbox' })).toBeVisible()

  await page.getByRole('button', { name: /Welcome to MediTrack/ }).click()
  await expect(page.getByRole('heading', { level: 2, name: 'Welcome to MediTrack' })).toBeVisible()
  await expect.poll(() => calls).toContain('read')

  // The token is never kept by the browser
  const stored = await page.evaluate(() => JSON.stringify({ ...localStorage, ...sessionStorage }))
  expect(stored).not.toContain(token)
  expect(page.url()).not.toContain(token)

  // On a phone the profile and the sign-out are in the side menu
  const menu = page.getByRole('button', { name: 'Menu' })
  if (await menu.isVisible()) {
    if (await page.getByRole('button', { name: /Back/ }).isVisible()) await page.getByRole('button', { name: /Back/ }).click()
    await menu.click()
  }
  await expect(page.getByText('Ana Torres')).toBeVisible()
  await expect(page.getByText('Patient', { exact: true })).toBeVisible()
  await page.getByRole('button', { name: 'Sign out' }).click()
  // The sign-out asks first; the session stays open until it is confirmed
  await page.getByRole('alertdialog').getByRole('button', { name: 'Sign out' }).click()
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible()
  expect(calls).toEqual(['register', 'login', 'login', 'list', 'read'])
})

test('the interface switches to Spanish', async ({ page }) => {
  await page.goto('/')
  await page.getByRole('button', { name: 'ES', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Seguimiento confiable de derivaciones médicas' })).toBeVisible()
  await page.getByRole('button', { name: 'Iniciar sesión' }).click()
  await page.getByRole('button', { name: 'Iniciar sesión' }).click()
  await expect(page.getByText('Este campo es obligatorio')).toHaveCount(2)
})
