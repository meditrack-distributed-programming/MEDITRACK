// Sign-in of the desktop app through Keycloak. The person types the username and the password in the
// form of the app; the main process sends them once to Keycloak (password grant, only for the client
// meditrack-desktop) and never stores them. The page of the app gets only the access token; the
// refresh token stays in the main process, encrypted on disk.
const CLIENT_ID = 'meditrack-desktop'
// Longer than the worst answer of Keycloak, which waits for the directory up to 5 s to connect and
// 10 s to read (realm, connectionTimeout and readTimeout of samba-ad)
const CALL_TIMEOUT_MS = 20_000

/** One call to the token address of Keycloak. Null means Keycloak refused the credentials or the session. */
async function tokenCall(fetch, oidc, fields) {
  const response = await fetch(`${oidc}/token`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ client_id: CLIENT_ID, ...fields }),
    signal: AbortSignal.timeout(CALL_TIMEOUT_MS),
  })
  // 400 invalid_grant: wrong credentials, a disabled or locked account, or a closed session
  if (response.status === 400 || response.status === 401) return null
  if (!response.ok) throw new Error(`Keycloak answered ${response.status}`)
  return response.json()
}

/**
 * The three operations the page of the app may ask for. `store` keeps the refresh token encrypted
 * (save, load, clear). `fetch` makes the calls: in the app it is `net.fetch` of Electron, which uses
 * the network of Chromium (the proxy and the certificates of Windows); the tests pass their own.
 */
function keycloakSignIn({ keycloakUrl, store, fetch }) {
  const oidc = `${keycloakUrl.replace(/\/$/, '')}/realms/meditrack/protocol/openid-connect`

  // The refresh token stays here; the page gets only what it needs to call the services
  async function keep(tokens) {
    if (!tokens) {
      await store.clear()
      return null
    }
    await store.save(tokens.refresh_token)
    return { access_token: tokens.access_token, expires_in: tokens.expires_in }
  }

  return {
    /** Null when Keycloak refuses the username or the password; the reason is never told apart. */
    async signIn(username, password) {
      return keep(await tokenCall(fetch, oidc, { grant_type: 'password', scope: 'openid', username, password }))
    },

    /** A new access token after the app opens or before the current one expires. */
    async renew() {
      const refreshToken = await store.load()
      if (!refreshToken) return null
      return keep(await tokenCall(fetch, oidc, { grant_type: 'refresh_token', refresh_token: refreshToken }))
    },

    /** Forgets the session on this computer first, then closes it in Keycloak. */
    async signOut() {
      const refreshToken = await store.load()
      await store.clear()
      if (!refreshToken) return
      try {
        await fetch(`${oidc}/logout`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
          body: new URLSearchParams({ client_id: CLIENT_ID, refresh_token: refreshToken }),
          signal: AbortSignal.timeout(CALL_TIMEOUT_MS),
        })
      } catch {
        // Keycloak cannot be reached: the session is closed on this computer anyway
      }
    },
  }
}

/**
 * Address of Keycloak, in this order: the variable MEDITRACK_KEYCLOAK_URL (development), the address
 * the installer of each environment carries in its package.json (keycloakUrl, written by the deploy
 * job), and the Keycloak of the local compose.
 */
function keycloakAddress(env, metadata) {
  return env.MEDITRACK_KEYCLOAK_URL || metadata.keycloakUrl || 'http://localhost:8180'
}

module.exports = { keycloakAddress, keycloakSignIn }
