import { execFileSync } from 'node:child_process'
import { expect, test, type APIRequestContext } from '@playwright/test'
import { fillKeycloakForm } from '../ui/keycloak.ts'

const patientPassword = process.env.E2E_PATIENT_PASSWORD!
// The subject of patient01 in the tokens of Keycloak, which MS-06 uses as the owner of the inbox
const patientId = process.env.E2E_PATIENT_ID!
const clientSecret = process.env.E2E_CLIENT_SECRET!
const notificationsDirect = 'http://localhost:18086'
const keycloakToken = 'http://localhost:18180/realms/meditrack/protocol/openid-connect/token'
// The database of MS-01 in the system that tests/system/run.sh starts (Compose project meditrack-ci)
const identityDatabase = 'meditrack-ci-postgres-1'

type Notice = { type: string; title: string; message: string }

// The notice that n8n creates when a patient opens the verification link (workflow patient-emails)
const welcome: Notice = {
  type: 'WELCOME',
  title: 'Welcome to MediTrack',
  message: 'Your account is active. You can now sign in.',
}

/** Creates a notice exactly as n8n does: service token of Keycloak, then MS-06. */
async function createNoticeAsAutomation(
  request: APIRequestContext, recipientId: string, notice: Notice, idempotencyKey: string) {
  const service = await request.post(keycloakToken, {
    form: { grant_type: 'client_credentials', client_id: 'meditrack-n8n', client_secret: clientSecret },
  })
  expect(service.status()).toBe(200)

  const created = await request.post(`${notificationsDirect}/internal/v1/notices`, {
    headers: {
      Authorization: `Bearer ${(await service.json()).access_token}`,
      'Idempotency-Key': idempotencyKey,
    },
    data: { recipient_id: recipientId, ...notice },
  })
  expect(created.status()).toBe(201)
}

/**
 * The data of an event of MS-01 about this user, read from its outbox. The test system has no n8n,
 * so the events wait there: this is what n8n would receive, such as the link it sends by email.
 */
function outboxEvent(type: string, username: string): Record<string, string> {
  // The values travel as psql variables, never pasted into the query
  const payload = execFileSync('docker', [
    'exec', '-i', identityDatabase, 'psql', '-U', 'ms01', '-d', 'ms01', '-tA',
    '-v', `type=${type}`, '-v', `username=${username}`,
  ], {
    input: "SELECT payload FROM outbox_events WHERE event_type = :'type' AND payload->>'username' = :'username';",
    encoding: 'utf8',
  }).trim()
  expect(payload, `the ${type} event of ${username}`).not.toBe('')
  return JSON.parse(payload)
}

test('a patient reads a notice created by the automation and keeps the session', async ({ page, request }) => {
  expect(patientId).toBeTruthy()
  const title = `Referral update ${Date.now()}`
  await createNoticeAsAutomation(request, patientId,
    { type: 'E2E_TEST', title, message: 'Notice of the end-to-end test.' }, `e2e:${Date.now()}`)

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

test('a new patient verifies the email, signs in through Keycloak and reads the welcome notice', async ({ page, request }) => {
  const username = `e2e${Date.now() % 100_000_000}`
  const password = `Synthetic-${Date.now()}`
  // A new identity card each run (the synthetic patients use 99000000nn)
  const nationalId = `8${String(Date.now()).slice(-9)}`

  // 1. Registration in the web client: MS-01 creates a disabled account in the directory
  await page.goto('/')
  await page.getByRole('button', { name: 'Create patient account' }).click()
  await page.getByLabel('Given name').fill('Ana')
  await page.getByLabel('Surname').fill('Torres')
  await page.getByLabel('National ID').fill(nationalId)
  await page.getByLabel('Birth date').fill('1990-03-14')
  await page.getByLabel('Sex').selectOption('FEMALE')
  // The list comes from the public catalog of MS-02, read without a token
  await page.getByLabel('Which health center do you attend?').selectOption('center-a')
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Email').fill(`${username}@example.com`)
  await page.getByLabel('Password', { exact: true }).fill(password)
  await page.getByLabel('Confirm password').fill(password)
  await page.getByRole('button', { name: 'Create account' }).click()
  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible()

  // 2. Before the email is verified, Keycloak refuses the account and the person stays on its page
  await page.getByRole('button', { name: 'Go to sign in' }).click()
  await page.getByRole('button', { name: 'Sign in' }).click()
  await fillKeycloakForm(page, username, password)
  await expect(page.locator('#input-error, .alert-error').first()).toBeVisible()
  await expect(page).toHaveURL(/\/realms\/meditrack\//)

  // 3. The link of the verification email enables the account in the directory
  const registered = outboxEvent('PatientRegistered', username)
  await page.goto(registered.verification_url)
  await expect(page.getByRole('heading', { name: 'Your MediTrack account is active' })).toBeVisible()

  // 4. n8n welcomes the patient: the notice goes to the account id of the activation event, which
  // must be the sub of the token of Keycloak, or the patient never sees it
  const activated = outboxEvent('PatientActivated', username)
  await createNoticeAsAutomation(request, activated.account_id, welcome, `welcome:${activated.account_id}`)

  // 5. The patient signs in through Keycloak and reads the welcome notice in the inbox
  await page.goto('/')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByRole('button', { name: 'Sign in' }).click()
  await fillKeycloakForm(page, username, password)
  await expect(page.getByRole('heading', { name: 'My referrals' })).toBeVisible()
  await page.getByRole('complementary', { name: 'Main navigation' }).getByRole('button', { name: 'Inbox' }).click()
  await page.getByRole('button', { name: new RegExp(welcome.title) }).click()
  await expect(page.getByRole('heading', { level: 2, name: welcome.title })).toBeVisible()
})
