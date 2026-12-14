// Types written from the two contracts: services/ms03-referrals/openapi.yaml and
// services/ms02-facilities/openapi.yaml. A change in a contract must be copied here.

export type ReferralStatus = 'SUBMITTED' | 'RECEIVED' | 'ACCEPTED' | 'RETURNED' | 'CLOSED'
export type HistoryAction = 'SUBMITTED' | 'RECEIVED' | 'ACCEPTED' | 'RETURNED' | 'RESUBMITTED' | 'CLOSED'
export type ReferralType = 'INTERNAL' | 'EXTERNAL'

export const referralStatuses: ReferralStatus[] = ['SUBMITTED', 'RECEIVED', 'ACCEPTED', 'RETURNED', 'CLOSED']

/** The roles that work with referrals. ADMIN and SUPERVISOR have no access. */
export type ReferralRole =
  | 'ORIGINATING_PHYSICIAN'
  | 'ORIGINATING_COORDINATOR'
  | 'RECEIVING_COORDINATOR'
  | 'PATIENT'

export interface Referral {
  id: string
  patientId: string
  originFacilityId: string
  destinationFacilityId: string
  referralType: ReferralType
  authorizationCode?: string
  /** Left out when the caller is a patient */
  summary?: string
  status: ReferralStatus
  version: number
  physicianSubject: string
  submittedAt: string
  updatedAt: string
  receiptDeadline: string
}

export interface HistoryEntry {
  action: HistoryAction
  fromStatus?: ReferralStatus
  toStatus: ReferralStatus
  version: number
  actorSubject: string
  actorRole: 'ORIGINATING_PHYSICIAN' | 'ORIGINATING_COORDINATOR' | 'RECEIVING_COORDINATOR'
  facilityId: string
  /** Only on RETURNED entries, and never for a patient */
  reason?: string
  occurredAt: string
}

export interface ReferralDetail extends Referral {
  /** Oldest first */
  history: HistoryEntry[]
}

export interface ReferralPage {
  items: Referral[]
  page: number
  size: number
  totalItems: number
}

export interface SubmitReferralRequest {
  patientId: string
  destinationFacilityId: string
  authorizationCode?: string
  summary: string
}

/** Every field is optional; an absent field keeps its value */
export interface ResubmitReferralRequest {
  destinationFacilityId?: string
  authorizationCode?: string
  summary?: string
}

export interface ReferralFilters {
  q?: string
  status?: ReferralStatus
  facilityId?: string
  /** Moment of the last change, UTC, inclusive */
  from?: string
  /** Moment of the last change, UTC, exclusive */
  to?: string
  page?: number
  size?: number
}

export interface Facility {
  id: string
  name: string
  networkId: string
  careLevel: 'PRIMARY' | 'SECONDARY' | 'TERTIARY'
  traumatologyEnabled: boolean
  active: boolean
}
