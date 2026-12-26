/** The signed-in person. It lives in memory only: never in storage, the address or the logs; after a reload the open Keycloak session (or, in the desktop and mobile apps, the token in the secure storage of the device) restores it. */
export interface Session {
  token: string
  username: string
  /** Full name from the directory; null when the directory has none */
  name: string | null
  roles: string[]
  /** Facility of a staff member (claim `facility_id`); null for patients and administrators */
  facilityId: string | null
  /** Synthetic code of the patient (claim `patient_id`); null for staff */
  patientId: string | null
  expiresAt: number
}

/**
 * Reads the roles and the name from the token. The signature is checked by the services.
 * A Keycloak token carries the username (preferred_username); it wins over the given one.
 */
export function createSession(token: string, username: string, expiresIn: number): Session {
  let roles: string[] = []
  let name: string | null = null
  let facilityId: string | null = null
  let patientId: string | null = null
  try {
    const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
    // The payload is UTF-8: names may have accents
    const bytes = Uint8Array.from(atob(payload), (char) => char.charCodeAt(0))
    const claims = JSON.parse(new TextDecoder().decode(bytes)) as {
      roles?: unknown
      name?: unknown
      facility_id?: unknown
      patient_id?: unknown
      preferred_username?: unknown
    }
    if (Array.isArray(claims.roles)) roles = claims.roles.map(String)
    if (typeof claims.name === 'string' && claims.name.trim()) name = claims.name.trim()
    if (typeof claims.facility_id === 'string') facilityId = claims.facility_id
    if (typeof claims.patient_id === 'string') patientId = claims.patient_id
    if (typeof claims.preferred_username === 'string') username = claims.preferred_username
  } catch {
    // A token that cannot be read still works against the services
  }
  return { token, username, name, roles, facilityId, patientId, expiresAt: Date.now() + expiresIn * 1000 }
}
