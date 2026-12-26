import { expect, test, type Page } from '@playwright/test'
import { fillKeycloakForm } from '../e2e/keycloak.ts'

// The administrator changes the catalog of MS-02 with the real system, and a physician sees the
// change among the destinations of a new referral. Nothing is faked. tests/system/run.sh gives the
// passwords of the synthetic users.

test.skip(Number(process.env.E2E_REFERRALS ?? '0') === 0, 'MS-02 and MS-03 are not in this branch yet')

const passwords = {
  mtadmin01: process.env.E2E_ADMIN_PASSWORD!,
  physician01: process.env.E2E_PHYSICIAN_PASSWORD!,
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

async function openFacility(page: Page, name: string) {
  await page.getByRole('button', { name: 'Facilities' }).click()
  await page.getByLabel('Search facilities').fill(name)
  await page.getByRole('button', { name: new RegExp(name) }).click()
  await expect(page.getByRole('heading', { level: 2, name })).toBeVisible()
}

async function destinationsOfPhysician(page: Page) {
  await signIn(page, 'physician01', 'My referrals')
  await page.getByRole('button', { name: 'New referral' }).click()
  // The destinations arrive from MS-02 a moment later; Hospital B is always among them
  await expect(page.getByLabel('Destination').locator('option', { hasText: 'Hospital B' })).toHaveCount(1)
  const options = await page.getByLabel('Destination').locator('option').allTextContents()
  await page.getByRole('button', { name: 'Cancel' }).click()
  await signOut(page)
  return options
}

test('the administrator creates, edits and deactivates a facility, and physicians follow the catalog', async ({ page }) => {
  test.setTimeout(120_000)
  // A new id in each run, so the test also works on a database that was not emptied
  const id = `e2e-clinic-${Date.now()}`
  const name = `Clinic ${id}`
  const renamed = `${name} North`

  // 1. The administrator adds the facility to the network of Health Center A, with traumatology
  await signIn(page, 'mtadmin01', 'Inbox')
  await page.getByRole('button', { name: 'Facilities' }).click()
  await page.getByRole('button', { name: 'New facility' }).click()
  // The list above has its own Network and Traumatology filters: the fields are read inside the form
  const form = page.getByRole('article')
  await form.getByLabel('Facility id', { exact: true }).fill(id)
  await form.getByLabel('Name', { exact: true }).fill(name)
  await form.getByLabel('Network', { exact: true }).fill('network-north')
  await form.getByLabel('Care level', { exact: true }).selectOption('SECONDARY')
  await form.getByLabel('Traumatology', { exact: true }).selectOption('yes')
  await form.getByRole('button', { name: 'Create facility' }).click()
  await expect(page.getByRole('heading', { level: 2, name })).toBeVisible()

  // 2. ...and corrects its name: only the name travels
  await form.getByRole('button', { name: 'Edit', exact: true }).click()
  await form.getByLabel('Name', { exact: true }).fill(renamed)
  await form.getByRole('button', { name: 'Save changes' }).click()
  await expect(page.getByRole('heading', { level: 2, name: renamed })).toBeVisible()
  await signOut(page)

  // 3. The physician can send referrals to it
  expect(await destinationsOfPhysician(page)).toContain(renamed)

  // 4. The administrator deactivates it after confirming
  await signIn(page, 'mtadmin01', 'Inbox')
  await openFacility(page, renamed)
  await page.getByRole('button', { name: 'Deactivate' }).click()
  await expect(page.getByRole('heading', { name: `Deactivate ${renamed}?` })).toBeVisible()
  await page.getByRole('button', { name: 'Deactivate' }).click()
  await expect(page.getByRole('article').locator('.status')).toHaveText('Inactive')
  await signOut(page)

  // 5. It is no longer offered as a destination
  expect(await destinationsOfPhysician(page)).not.toContain(renamed)
})
