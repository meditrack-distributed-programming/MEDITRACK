import { expect, test, type APIRequestContext } from '@playwright/test'
import { fillKeycloakForm } from '../e2e/keycloak.ts'

const patientPassword = process.env.E2E_PATIENT_PASSWORD!
const clientSecret = process.env.E2E_CLIENT_SECRET!
const notificationsDirect = 'http://localhost:18086'

/** Creates a notice for patient01 exactly as n8n does: service token, then MS-06. */
async function createNoticeAsAutomation(request: APIRequestContext, title: string) {
  const login = await request.post('/api/v1/auth/login', {
    data: { username: 'patient01', password: patientPassword },
  })
  expect(login.status()).toBe(200)
  const patientToken = (await login.json()).access_token as string
  const accountId = JSON.parse(Buffer.from(patientToken.split('.')[1], 'base64url').toString()).sub

  const service = await request.post('/api/v1/auth/token', {
    headers: { Authorization: `Basic ${Buffer.from(`n8n:${clientSecret}`).toString('base64')}` },
    form: { grant_type: 'client_credentials' },
  })
  expect(service.status()).toBe(200)

  const created = await request.post(`${notificationsDirect}/internal/v1/notices`, {
    headers: {
      Authorization: `Bearer ${(await service.json()).access_token}`,
      'Idempotency-Key': `e2e:${Date.now()}`,
    },
    data: { recipient_id: accountId, type: 'E2E_TEST', title, message: 'Notice of the end-to-end test.' },
  })
  expect(created.status()).toBe(201)
}

test('a patient reads a notice created by the automation and keeps the session', async ({ page, request }) => {
  const title = `Referral update ${Date.now()}`
  await createNoticeAsAutomation(request, title)

  await page.goto('/')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByRole('button', { name: 'Sign in' }).click()
  await fillKeycloakForm(page, 'patient01', patientPassword)
  // A patient opens on the referrals; the notice is in the inbox
  await expect(page.getByRole('heading', { name: 'My referrals' })).toBeVisible()
  await page.getByRole('complementary', { name: 'Main navigation' }).getByRole('button', { name: 'Inbox' }).click()
  await expect(page.getByRole('heading', { name: 'Inbox' })).toBeVisible()

  const read = page.waitForResponse((answer) => answer.request().method() === 'PATCH')
  await page.getByRole('button', { name: new RegExp(title) }).click()
  await expect(page.getByRole('heading', { level: 2, name: title })).toBeVisible()
  expect((await read).status()).toBe(200)

  // The session survives a reload: the open session of Keycloak signs the person in again silently
  await page.reload()
  await expect(page.getByRole('heading', { name: 'My referrals' })).toBeVisible()
})

test('a new patient is registered in the directory but cannot sign in before verifying', async ({ page }) => {
  const username = `e2e${Date.now() % 100_000_000}`
  const password = `Synthetic-${Date.now()}`

  await page.goto('/')
  await page.getByRole('button', { name: 'Create patient account' }).click()
  await page.getByLabel('Given name').fill('Ana')
  await page.getByLabel('Surname').fill('Torres')
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Email').fill(`${username}@example.com`)
  await page.getByLabel('Password', { exact: true }).fill(password)
  await page.getByLabel('Confirm password').fill(password)
  await page.getByRole('button', { name: 'Create account' }).click()
  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible()

  await page.getByRole('button', { name: 'Go to sign in' }).click()
  await page.getByRole('button', { name: 'Sign in' }).click()
  await fillKeycloakForm(page, username, password)
  // The account is disabled in the directory until the email is verified: Keycloak refuses it and
  // the person stays on its sign-in page
  await expect(page.locator('#input-error, .alert-error').first()).toBeVisible()
  await expect(page).toHaveURL(/\/realms\/meditrack\//)
  await expect(page.getByRole('heading', { name: 'Inbox' })).toHaveCount(0)
})
