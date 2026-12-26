import { expect, type Page } from '@playwright/test'

// A stand-in for the Keycloak of the realm meditrack: its sign-in page, the exchange of the code for
// the tokens and the sign-out. The browser really leaves for it and comes back with a code, as with
// the real one; the real Keycloak is used by the end-to-end tests in e2e/.

export const PASSWORD = 'Synthetic-Pass-2026'

const endpoint = (name: string) => new RegExp(`/realms/meditrack/protocol/openid-connect/${name}(\\?|$)`)
// Keycloak answers the browser from another origin: the token call needs CORS
const cors = { 'Access-Control-Allow-Origin': '*' }

function signInPage(redirectUri: string, state: string, error: boolean) {
  return `<!doctype html><html lang="en"><head><title>Sign in</title></head><body><main>
    <h1>Sign in</h1>
    ${error ? '<p role="alert">Invalid credentials</p>' : ''}
    <form method="post" action="/fake-keycloak/sign-in">
      <input type="hidden" name="redirect_uri" value="${redirectUri}">
      <input type="hidden" name="state" value="${state}">
      <label for="username">Username</label><input id="username" name="username">
      <label for="password">Password</label><input id="password" name="password" type="password">
      <button type="submit">Sign in</button>
    </form></main></body></html>`
}

/** Answers like Keycloak with this access token. Each sign-in attempt adds "login" to calls. */
export async function fakeKeycloak(page: Page, token: string, calls: string[] = []) {
  await page.route(endpoint('auth'), (route) => {
    const query = new URL(route.request().url()).searchParams
    return route.fulfill({
      contentType: 'text/html',
      body: signInPage(query.get('redirect_uri')!, query.get('state')!, false),
    })
  })
  await page.route('**/fake-keycloak/sign-in', (route) => {
    const form = new URLSearchParams(route.request().postData() ?? '')
    calls.push('login')
    if (form.get('password') !== PASSWORD) {
      return route.fulfill({
        contentType: 'text/html',
        body: signInPage(form.get('redirect_uri')!, form.get('state')!, true),
      })
    }
    // Back to the web client with a code and the state it sent
    const back = new URL(form.get('redirect_uri')!)
    back.searchParams.set('code', 'code-of-the-test')
    back.searchParams.set('state', form.get('state')!)
    return route.fulfill({ status: 302, headers: { location: back.href } })
  })
  await page.route(endpoint('token'), (route) =>
    route.fulfill({
      status: 200,
      headers: cors,
      json: { access_token: token, expires_in: 900, refresh_token: 'refresh-of-the-test', id_token: 'id-of-the-test' },
    }))
  await page.route(endpoint('logout'), (route) => {
    const back = new URL(route.request().url()).searchParams.get('post_logout_redirect_uri')!
    return route.fulfill({ status: 302, headers: { location: back } })
  })
}

/** From the home screen: "Sign in", then the page of Keycloak, then back in the web client. */
export async function signIn(page: Page, username: string, password = PASSWORD) {
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByRole('button', { name: 'Sign in' }).click()
  await fillKeycloakForm(page, username, password)
}

/** Fills the sign-in page of Keycloak, fake or real: both use the labels Username and Password. */
export async function fillKeycloakForm(page: Page, username: string, password: string) {
  await expect(page.getByLabel('Username')).toBeVisible()
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Password', { exact: true }).fill(password)
  await page.getByRole('button', { name: 'Sign in' }).click()
}
