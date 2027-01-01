import { ApiError, bearer, call } from '../api'
import { auditUrl } from '../config'

/** One entry of the trail that MS-09 keeps (schema AuditEntry of its openapi.yaml). */
export interface AuditEntry {
  eventId: string
  /** ISO instant, for example 2026-12-31T15:04:05Z */
  occurredAt: string
  sourceService: string
  /** For example REFERRAL_SUBMITTED */
  action: string
  resourceType: string
  resourceId: string
  /** The subject of the token of the person, or "system" */
  actorSubject: string
  actorRole: string
  correlationId: string | null
}

export interface AuditPage {
  items: AuditEntry[]
  page: number
  size: number
  hasMore: boolean
}

/** A search names one referral (its id) or one request (its correlation id). */
export interface AuditSearch {
  by: 'resource' | 'correlation'
  value: string
}

const PAGE_SIZE = 50

/** One page of the trail, oldest first. Only AUDITOR and ADMIN may read it (403 for anyone else). */
export function searchAuditTrail(token: string, search: AuditSearch, page = 0) {
  const query = new URLSearchParams({
    [search.by === 'resource' ? 'resourceId' : 'correlationId']: search.value,
    page: String(page),
    size: String(PAGE_SIZE),
  })
  return call<AuditPage>(`${auditUrl}/api/v1/audit?${query}`, { headers: bearer(token) })
}

/** The same rule as MS-09: a referral id (uuid) or a correlation id. */
export function isValidAuditId(value: string) {
  return /^[A-Za-z0-9-]{1,64}$/.test(value)
}

/** The text for a failed call, in English: the screen translates it. */
export function auditErrorMessage(error: unknown): string {
  const status = error instanceof ApiError ? error.status : 0
  if (status === 0) return "We can't reach MediTrack. Check your connection and try again."
  if (status === 403) return 'You are not allowed to do this.'
  if (status === 503) return 'The service is temporarily unavailable. Please try again in a few minutes.'
  return 'We could not load the audit trail.'
}
