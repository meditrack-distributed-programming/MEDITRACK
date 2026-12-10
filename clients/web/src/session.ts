/** The signed-in person. It lives in memory only: never in storage, the address or the logs; after a reload the HttpOnly session cookie of MS-01 (or, in the desktop and mobile apps, the token in the secure storage of the device) restores it. */
export interface Session {
  token: string
  username: string
  /** Full name from the directory; null when the directory has none */
  name: string | null
  roles: string[]
  expiresAt: number
}

/** Reads the roles and the name from the token. The signature is checked by the services. */
export function createSession(token: string, username: string, expiresIn: number): Session {
  let roles: string[] = []
  let name: string | null = null
  try {
    const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
    // The payload is UTF-8: names may have accents
    const bytes = Uint8Array.from(atob(payload), (char) => char.charCodeAt(0))
    const claims = JSON.parse(new TextDecoder().decode(bytes)) as { roles?: unknown; name?: unknown }
    if (Array.isArray(claims.roles)) roles = claims.roles.map(String)
    if (typeof claims.name === 'string' && claims.name.trim()) name = claims.name.trim()
  } catch {
    // A token that cannot be read still works against the services
  }
  return { token, username, name, roles, expiresAt: Date.now() + expiresIn * 1000 }
}
