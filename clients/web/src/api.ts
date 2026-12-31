import { identityUrl, notificationsUrl } from './config'
import { secureSession, type DesktopTokens, type SecureSession } from './nativeSession'
import { CLIENT_ID, readAnswer, realmUrl, redirectUri, signInUrl, signOutUrl } from './oidc'

/** A failed call. Status 0 means the service could not be reached. */
export class ApiError extends Error {
  readonly status: number
  readonly detail: string

  constructor(status: number, detail = '') {
    super(status === 0 ? 'Network error' : `HTTP ${status}`)
    this.status = status
    this.detail = detail
  }
}

export interface Notice {
  id: string
  type: string
  title: string
  message: string
  created_at: string
  read_at: string | null
}

export interface NoticePage {
  items: Notice[]
  next_cursor: string | null
}

const TIMEOUT_MS = 10_000

export async function call<T>(url: string, init: RequestInit = {}, timeoutMs = TIMEOUT_MS): Promise<T> {
  let response: Response
  try {
    response = await fetch(url, { ...init, signal: AbortSignal.timeout(timeoutMs) })
  } catch (error) {
    // A service that answers too slowly is reachable but unavailable; anything else is the network
    if (error instanceof DOMException && error.name === 'TimeoutError') throw new ApiError(503, 'timeout')
    throw new ApiError(0)
  }
  if (!response.ok) {
    let detail = ''
    try {
      // Problem details (RFC 9457): only the human-readable detail is used
      detail = String((await response.json()).detail ?? '')
    } catch {
      // A body that is not JSON carries no detail
    }
    throw new ApiError(response.status, detail)
  }
  return (await response.json()) as T
}

export const json = { 'Content-Type': 'application/json' }
export const bearer = (token: string) => ({ Authorization: `Bearer ${token}` })

interface TokenBody {
  access_token: string
  expires_in: number
  // The browser keeps it in memory, the mobile app in the Android Keystore
  refresh_token?: string
  // Only Keycloak: needed to close its session
  id_token?: string
}

export interface Renewed {
  token: string
  expiresIn: number
  username: string
}

// Keycloak puts the username in the access token (claim preferred_username), read by createSession
const renewed = (body: TokenBody): Renewed => ({
  token: body.access_token,
  expiresIn: body.expires_in,
  username: '',
})

/** Only the browser signs in on the Keycloak page; desktop and mobile show the form of the app. */
export const signsInOnKeycloakPage = () => !window.meditrackDesktop && secureSession() === null

// ---- Browser: Keycloak ----------------------------------------------------------------------

// The Keycloak tokens of the browser stay in memory only. After a reload the open session of
// Keycloak brings them back without asking for the password again (silent sign-in).
let keycloak: { refreshToken: string | null; idToken: string | null } | null = null

// Tells a reload that the person was signed in, so a silent sign-in is worth trying. No token here.
const SIGNED_IN_KEY = 'meditrack.signed_in'

/** Leaves for the Keycloak sign-in page. With silent, Keycloak returns at once without a page. */
export async function startSignIn(silent = false, language?: string) {
  window.location.assign(await signInUrl(silent, language))
}

async function keycloakTokens(fields: Record<string, string>) {
  const body = await call<TokenBody>(`${realmUrl}/token`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ client_id: CLIENT_ID, ...fields }),
  })
  keycloak = { refreshToken: body.refresh_token ?? null, idToken: body.id_token ?? keycloak?.idToken ?? null }
  return renewed(body)
}

/**
 * Called when the web client opens. It finishes a sign-in that comes back from Keycloak, or tries
 * a silent one after a reload. Null means there is no session and the home screen is shown.
 */
async function restoreInBrowser(): Promise<Renewed | null> {
  const answer = readAnswer(new URL(window.location.href))
  if (answer.kind !== 'none') {
    // The code works once and must not stay in the address or in the history
    window.history.replaceState(null, '', redirectUri())
  }
  if (answer.kind === 'code') {
    const session = await keycloakTokens({
      grant_type: 'authorization_code',
      code: answer.code,
      redirect_uri: redirectUri(),
      code_verifier: answer.verifier,
    })
    sessionStorage.setItem(SIGNED_IN_KEY, 'yes')
    return session
  }
  if (answer.kind === 'refused') {
    // For example login_required after a silent try: the Keycloak session is over
    sessionStorage.removeItem(SIGNED_IN_KEY)
    return null
  }
  if (sessionStorage.getItem(SIGNED_IN_KEY)) {
    await startSignIn(true)
    // The page is leaving for Keycloak: nothing is shown until it comes back
    return new Promise<never>(() => {})
  }
  return null
}

// ---- Desktop: Keycloak through the main process -----------------------------------------------

/**
 * One call to the main process, which talks to Keycloak and keeps the refresh token; the page gets
 * only the access token. The username comes from the token (claim preferred_username).
 */
async function askDesktop(call: () => Promise<DesktopTokens | null>): Promise<Renewed> {
  let tokens: DesktopTokens | null
  try {
    tokens = await call()
  } catch {
    // Keycloak could not be reached
    throw new ApiError(0)
  }
  // Keycloak refused the credentials, or no session is kept on this computer: as a 401 of the API
  if (!tokens) throw new ApiError(401)
  return { token: tokens.access_token, expiresIn: tokens.expires_in, username: '' }
}

// ---- Mobile: Keycloak from the form of the app -------------------------------------------------

// The mobile app sends its form to Keycloak with its own client and keeps the refresh token in the
// Android Keystore. CapacitorHttp makes the calls from the native layer, so CORS does not apply.
const ANDROID_CLIENT_ID = 'meditrack-android'
// Longer than the worst answer of Keycloak, which waits for the directory up to 15 seconds
const KEYCLOAK_TIMEOUT_MS = 20_000

async function deviceTokens(store: SecureSession, fields: Record<string, string>): Promise<Renewed> {
  let body: TokenBody
  try {
    body = await call<TokenBody>(
      `${realmUrl}/token`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({ client_id: ANDROID_CLIENT_ID, ...fields }),
      },
      KEYCLOAK_TIMEOUT_MS,
    )
  } catch (error) {
    // 400 invalid_grant: wrong credentials, a disabled or locked account, or a closed session.
    // Nothing kept on the device is of use, and the screen gets the same 401 as from the API
    if (error instanceof ApiError && error.status === 400) {
      await store.clear()
      throw new ApiError(401)
    }
    throw error
  }
  if (body.refresh_token) await store.save(body.refresh_token)
  return renewed(body)
}

/** The form of the app: the desktop app sends it through its main process, mobile directly. */
export async function signIn(username: string, password: string): Promise<Renewed> {
  const desktop = window.meditrackDesktop
  if (desktop) return askDesktop(() => desktop.signIn(username, password))
  const store = secureSession()
  if (!store) throw new Error('The browser signs in on the Keycloak page')
  return deviceTokens(store, { grant_type: 'password', scope: 'openid', username, password })
}

async function renewOnDevice(): Promise<Renewed> {
  const store = secureSession()
  const refreshToken = await store?.load()
  // Nothing saved on this device: the person has to sign in
  if (!store || !refreshToken) throw new ApiError(401)
  return deviceTokens(store, { grant_type: 'refresh_token', refresh_token: refreshToken })
}

// ---- All ---------------------------------------------------------------------------------------

async function renew(): Promise<Renewed> {
  const desktop = window.meditrackDesktop
  if (desktop) return askDesktop(() => desktop.renew())
  if (!signsInOnKeycloakPage()) return renewOnDevice()
  if (!keycloak?.refreshToken) throw new ApiError(401)
  try {
    return await keycloakTokens({ grant_type: 'refresh_token', refresh_token: keycloak.refreshToken })
  } catch (error) {
    // Keycloak answers 400 invalid_grant when its session is over
    if (error instanceof ApiError && error.status === 400) throw new ApiError(401)
    throw error
  }
}

// One renewal at a time: a session token sent twice looks like a stolen one and closes the session
let renewing: Promise<Renewed> | null = null

/** A new access token before the current one expires. */
export function refreshSession() {
  renewing ??= renew().finally(() => {
    renewing = null
  })
  return renewing
}

// Once per page load: the code of Keycloak works only once, and React may run the start-up twice
let restoring: Promise<Renewed | null> | null = null

/** The session after the app opens: from Keycloak in the browser, from the device storage otherwise. */
export function restoreSession(): Promise<Renewed | null> {
  if (!signsInOnKeycloakPage()) return refreshSession()
  restoring ??= restoreInBrowser()
  return restoring
}

/** Ends the session; the person is signed out here even if the server cannot be reached. */
export async function signOut() {
  if (window.meditrackDesktop) {
    try {
      await window.meditrackDesktop.signOut()
    } catch {
      // The session ends here anyway
    }
    return
  }
  if (signsInOnKeycloakPage()) {
    const idToken = keycloak?.idToken ?? null
    keycloak = null
    sessionStorage.removeItem(SIGNED_IN_KEY)
    // Keycloak closes its own session and sends the person back to the home screen
    window.location.assign(signOutUrl(idToken))
    return
  }
  const store = secureSession()
  try {
    const refreshToken = await store?.load()
    // Forgotten on this device first, so a failed call to Keycloak cannot leave the session open here
    await store?.clear()
    if (refreshToken) {
      await fetch(`${realmUrl}/logout`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({ client_id: ANDROID_CLIENT_ID, refresh_token: refreshToken }),
      })
    }
  } catch {
    // The session ends here anyway
  }
}

export interface Registration {
  username: string
  password: string
  email: string
  givenName: string
  familyName: string
  // Data of the patient profile in MS-11 (form 053), created by the registration Saga (US-63)
  nationalId: string
  birthDate: string
  sex: 'FEMALE' | 'MALE'
  homeFacilityId: string
}

export function registerPatient(person: Registration) {
  return call<{ username: string; status: string }>(`${identityUrl}/api/v1/auth/register`, {
    method: 'POST',
    headers: json,
    body: JSON.stringify({
      username: person.username,
      password: person.password,
      email: person.email,
      given_name: person.givenName,
      family_name: person.familyName,
      national_id: person.nationalId,
      birth_date: person.birthDate,
      sex: person.sex,
      home_facility_id: person.homeFacilityId,
    }),
  })
}

export function listNotices(token: string, cursor?: string | null) {
  const query = new URLSearchParams({ limit: '20' })
  if (cursor) query.set('cursor', cursor)
  return call<NoticePage>(`${notificationsUrl}/api/v1/notifications?${query}`, {
    headers: bearer(token),
  })
}

export function markNoticeAsRead(token: string, id: string) {
  return call<Notice>(`${notificationsUrl}/api/v1/notifications/${encodeURIComponent(id)}/read`, {
    method: 'PATCH',
    headers: bearer(token),
  })
}
