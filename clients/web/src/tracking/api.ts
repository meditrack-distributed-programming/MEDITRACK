import { ApiError, bearer, call } from '../api'
import { trackingUrl } from '../config'

/** One referral that waits for the facility of the coordinator (schema PendingReferral of MS-05). */
export interface PendingReferral {
  referralId: string
  /** SUBMITTED waits for the receipt, RECEIVED for the review */
  stage: 'SUBMITTED' | 'RECEIVED'
  /** ISO instants, for example 2027-01-02T15:04:05Z */
  waitingSince: string
  deadline: string
  elapsedHours: number
  overdue: boolean
  originFacilityId: string
}

/**
 * The referrals that wait for the facility of the coordinator, the overdue ones first. MS-05 takes
 * the facility from the token; only a receiving coordinator may read it (403 for anyone else).
 */
export async function listPendingReferrals(token: string) {
  const page = await call<{ items: PendingReferral[] }>(`${trackingUrl}/api/v1/tracking/pending`, {
    headers: bearer(token),
  })
  return page.items
}

/** The text for a failed call, in English: the screen translates it. */
export function pendingErrorMessage(error: unknown): string {
  const status = error instanceof ApiError ? error.status : 0
  if (status === 0) return "We can't reach MediTrack. Check your connection and try again."
  if (status === 403) return 'You are not allowed to do this.'
  if (status === 503) return 'The service is temporarily unavailable. Please try again in a few minutes.'
  return 'We could not load the pending referrals.'
}
