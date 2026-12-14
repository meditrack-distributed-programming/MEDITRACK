import { identityUrl, notificationsUrl } from './config'
import { secureSession } from './nativeSession'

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

export async function call<T>(url: string, init: RequestInit = {}): Promise<T> {
  let response: Response
  try {
    response = await fetch(url, { ...init, signal: AbortSignal.timeout(TIMEOUT_MS) })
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
  username: string
  // Only for desktop and mobile apps; the browser gets the session in a cookie
  refresh_token?: string
}

// The session cookie is HttpOnly: the browser keeps and sends it, this code never sees it. The
// body is an empty JSON object because through AWS a request without a content type reaches MS-01
// as a form, which it refuses (415) before reading the cookie
const withSessionCookie: RequestInit = { credentials: 'include', headers: json, body: '{}' }

// Desktop and mobile cannot use the cookie: MS-01 answers them with the session token in the body,
// and they keep it in the secure storage of the device
const nativeClient = { 'X-MediTrack-Client': 'native' }
const sessionBody = (refreshToken: string) => JSON.stringify({ refresh_token: refreshToken })

export async function signIn(username: string, password: string) {
  const store = secureSession()
  const body = await call<TokenBody>(`${identityUrl}/api/v1/auth/login`, {
    ...(store ? {} : withSessionCookie),
    method: 'POST',
    headers: store ? { ...json, ...nativeClient } : json,
    body: JSON.stringify({ username, password }),
  })
  if (store && body.refresh_token) await store.save(body.refresh_token)
  return { token: body.access_token, expiresIn: body.expires_in }
}

interface Renewed {
  token: string
  expiresIn: number
  username: string
}

async function renew(): Promise<Renewed> {
  const store = secureSession()
  let body: TokenBody
  if (!store) {
    body = await call<TokenBody>(`${identityUrl}/api/v1/auth/refresh`, {
      ...withSessionCookie,
      method: 'POST',
    })
  } else {
    const refreshToken = await store.load()
    // Nothing saved on this device: the person has to sign in
    if (!refreshToken) throw new ApiError(401)
    try {
      body = await call<TokenBody>(`${identityUrl}/api/v1/auth/refresh`, {
        method: 'POST',
        headers: { ...json, ...nativeClient },
        body: sessionBody(refreshToken),
      })
    } catch (error) {
      // A token that MS-01 refuses is of no use any more
      if (error instanceof ApiError && error.status === 401) await store.clear()
      throw error
    }
    // Each session token works once: the new one replaces the old one
    if (body.refresh_token) await store.save(body.refresh_token)
  }
  return { token: body.access_token, expiresIn: body.expires_in, username: body.username }
}

// One renewal at a time: a session token sent twice looks like a stolen one and closes the session
let renewing: Promise<Renewed> | null = null

/** A new access token from the saved session, after a reload or before the token expires. */
export function refreshSession() {
  renewing ??= renew().finally(() => {
    renewing = null
  })
  return renewing
}

/** Closes the session in MS-01; the person is signed out here even if MS-01 cannot be reached. */
export async function signOut() {
  const store = secureSession()
  try {
    if (!store) {
      await fetch(`${identityUrl}/api/v1/auth/logout`, { ...withSessionCookie, method: 'POST' })
      return
    }
    const refreshToken = await store.load()
    // Forgotten on this device first, so a failed call to MS-01 cannot leave the session open here
    await store.clear()
    if (refreshToken) {
      await fetch(`${identityUrl}/api/v1/auth/logout`, {
        method: 'POST',
        headers: { ...json, ...nativeClient },
        body: sessionBody(refreshToken),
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
