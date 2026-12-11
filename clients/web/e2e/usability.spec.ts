import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'

// Usability of the screens reachable without an account, on a computer and on a phone

// The screens fade in. With "reduce motion", which the styles honour, the contrast is measured on
// the final colours and not on a half transparent frame
test.use({ contextOptions: { reducedMotion: 'reduce' } })

/** Fails on the accessibility problems that stop somebody from using the screen (WCAG 2.1 A and AA). */
async function expectAccessible(page: Page) {
  const results = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
  const serious = results.violations.filter((violation) => violation.impact === 'serious' || violation.impact === 'critical')
  expect(serious.map((violation) => `${violation.id}: ${violation.nodes.map((node) => node.target).join(', ')}`)).toEqual([])
}

async function expectNoSidewaysScroll(page: Page) {
  // An expression, because these tests are type-checked without the browser types
  const overflow = await page.evaluate<number>('document.documentElement.scrollWidth - document.documentElement.clientWidth')
  expect(overflow).toBeLessThanOrEqual(0)
}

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
