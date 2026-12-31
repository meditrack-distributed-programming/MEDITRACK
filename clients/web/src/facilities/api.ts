import { ApiError, bearer, call, json } from '../api'
import { facilitiesUrl } from '../config'
import type { CreateFacilityRequest, Facility, FacilityFilters, UpdateFacilityRequest } from './types'

const facilities = `${facilitiesUrl}/api/v1/facilities`

/** The catalog with the filters of the contract. Without `active` the service returns the active ones. */
export async function listFacilityCatalog(token: string, filters: FacilityFilters = {}) {
  const query = new URLSearchParams()
  for (const [name, value] of Object.entries(filters)) {
    if (value !== undefined && value !== '') query.set(name, String(value))
  }
  const page = await call<{ items: Facility[] }>(`${facilities}?${query}`, { headers: bearer(token) })
  return page.items
}

/**
 * The active facilities, read without a token: a person who registers is not signed in yet and
 * chooses the facility where they are treated (US-63).
 */
export async function listPublicFacilities() {
  const page = await call<{ items: Facility[] }>(`${facilities}?active=true`)
  return page.items
}

/** Active and inactive facilities can be read, so an old referral keeps showing its facility. */
export function getFacility(token: string, id: string) {
  return call<Facility>(`${facilities}/${encodeURIComponent(id)}`, { headers: bearer(token) })
}

/** Administrator only. The new facility is created active. */
export function createFacility(token: string, request: CreateFacilityRequest) {
  return call<Facility>(facilities, {
    method: 'POST',
    headers: { ...json, ...bearer(token) },
    body: JSON.stringify(request),
  })
}

/** Administrator only. Only the fields in `changes` travel; `active` deactivates or brings it back. */
export function updateFacility(token: string, id: string, changes: UpdateFacilityRequest) {
  return call<Facility>(`${facilities}/${encodeURIComponent(id)}`, {
    method: 'PATCH',
    headers: { ...json, ...bearer(token) },
    body: JSON.stringify(changes),
  })
}

/**
 * The text for a failed call, in English: the screens translate it. The detail of a 400 comes from
 * the service and says what is wrong with the data; no other detail is shown.
 */
export function facilityErrorMessage(error: unknown): string {
  const status = error instanceof ApiError ? error.status : 0
  if (status === 0) return "We can't reach MediTrack. Check your connection and try again."
  if (status === 400 && error instanceof ApiError && error.detail) return error.detail
  if (status === 400) return 'Check the data and try again.'
  if (status === 403) return 'You are not allowed to do this.'
  if (status === 404) return 'The facility was not found.'
  if (status === 409) return 'A facility with that id already exists.'
  if (status === 503) return 'The service is temporarily unavailable. Please try again in a few minutes.'
  return 'Something went wrong. Please try again.'
}
