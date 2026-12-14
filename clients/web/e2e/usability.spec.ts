import { expect, test, type Page } from '@playwright/test'
import { expectAccessible, expectNoSidewaysScroll } from './accessibility.ts'

// Usability of the screens reachable without an account, on a computer and on a phone

// The screens fade in. With "reduce motion", which the styles honour, the contrast is measured on
// the final colours and not on a half transparent frame
test.use({ contextOptions: { reducedMotion: 'reduce' } })

const screens = {
  home: async (_page: Page) => {},
  'sign in': async (page: Page) => page.getByRole('button', { name: 'Sign in' }).click(),
  registration: async (page: Page) => page.getByRole('button', { name: 'Create patient account' }).click(),
}

for (const [name, open] of Object.entries(screens)) {
  test(`the ${name} screen is accessible and fits the window`, async ({ page }) => {
    await page.goto('/')
    await open(page)
    await expect(page.getByRole('heading').first()).toBeVisible()
    await expectAccessible(page)
    await expectNoSidewaysScroll(page)
  })
}

test('the sign-in form works with the keyboard only', async ({ page }) => {
  await page.goto('/')
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByLabel('Username').focus()
  await page.keyboard.type('patient01')
  await page.keyboard.press('Tab')
  await expect(page.getByLabel('Password', { exact: true })).toBeFocused()
  // Submitting empty fields explains what is missing instead of failing silently
  await page.getByLabel('Username').fill('')
  await page.getByLabel('Username').press('Enter')
  await expect(page.getByText('This field is required').first()).toBeVisible()
})
