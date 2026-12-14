import { ApiError, bearer, call, json } from '../api'
import { facilitiesUrl, referralsUrl } from '../config'
import type {
  Facility,
  ReferralDetail,
  ReferralFilters,
  ReferralPage,
  ResubmitReferralRequest,
  SubmitReferralRequest,
} from './types'

const referrals = `${referralsUrl}/api/v1/referrals`

/** Every list goes through the search: it has the same visibility as the plain list. */
export function searchReferrals(token: string, filters: ReferralFilters = {}) {
  const query = new URLSearchParams()
  for (const [name, value] of Object.entries(filters)) {
    if (value !== undefined && value !== '') query.set(name, String(value))
  }
  return call<ReferralPage>(`${referrals}/search?${query}`, { headers: bearer(token) })
}

export function getReferral(token: string, id: string) {
  return call<ReferralDetail>(`${referrals}/${encodeURIComponent(id)}`, { headers: bearer(token) })
}

/** The origin facility comes from the token: the client never sends it. */
export function submitReferral(token: string, request: SubmitReferralRequest) {
  return call<ReferralDetail>(referrals, {
    method: 'POST',
    headers: { ...json, ...bearer(token) },
    body: JSON.stringify(request),
  })
}

type Command = 'receive' | 'accept' | 'close'

/** The three commands without a body. The answer is the complete new state. */
export function changeReferral(token: string, id: string, command: Command) {
  return call<ReferralDetail>(`${referrals}/${encodeURIComponent(id)}/${command}`, {
    method: 'POST',
    headers: bearer(token),
  })
}

export function returnReferral(token: string, id: string, reason: string) {
  return call<ReferralDetail>(`${referrals}/${encodeURIComponent(id)}/return`, {
    method: 'POST',
    headers: { ...json, ...bearer(token) },
    body: JSON.stringify({ reason }),
  })
}

export function resubmitReferral(token: string, id: string, request: ResubmitReferralRequest) {
  return call<ReferralDetail>(`${referrals}/${encodeURIComponent(id)}/resubmit`, {
    method: 'POST',
    headers: { ...json, ...bearer(token) },
    body: JSON.stringify(request),
  })
}

/** Active facilities by default; `active: false` brings the deactivated ones. */
export async function listFacilities(token: string, active = true) {
  const page = await call<{ items: Facility[] }>(`${facilitiesUrl}/api/v1/facilities?active=${active}`, {
    headers: bearer(token),
  })
  return page.items
}

/**
 * The text for a failed call, in English: the screens translate it. The detail of a 400 comes from
 * the service and says what is wrong with the data; no other detail is shown.
 */
export function errorMessage(error: unknown): string {
  const status = error instanceof ApiError ? error.status : 0
  if (status === 0) return "We can't reach MediTrack. Check your connection and try again."
  if (status === 400 && error instanceof ApiError && error.detail) return error.detail
  if (status === 400) return 'Check the data and try again.'
  if (status === 403) return 'You are not allowed to do this.'
  if (status === 404) return 'The referral was not found.'
  if (status === 409) return 'The referral changed in the meantime. Open it again to see its current state.'
  if (status === 503) return 'The service is temporarily unavailable. Please try again in a few minutes.'
  return 'Something went wrong. Please try again.'
}
