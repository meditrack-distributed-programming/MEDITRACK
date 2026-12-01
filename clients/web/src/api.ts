import { identityUrl, notificationsUrl } from './config'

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

async function call<T>(url: string, init: RequestInit = {}): Promise<T> {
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

const json = { 'Content-Type': 'application/json' }
const bearer = (token: string) => ({ Authorization: `Bearer ${token}` })

export async function signIn(username: string, password: string) {
  const body = await call<{ access_token: string; expires_in: number }>(
    `${identityUrl}/api/v1/auth/login`,
    { method: 'POST', headers: json, body: JSON.stringify({ username, password }) },
  )
  return { token: body.access_token, expiresIn: body.expires_in }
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
