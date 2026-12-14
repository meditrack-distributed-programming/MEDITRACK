import type { Session } from '../session'
import type { ReferralRole, ReferralStatus } from './types'

// What each role may do with a referral. The services decide in the end (a wrong guess here only
// shows or hides a button); this single place keeps the screens from contradicting each other.

const referralRoles: ReferralRole[] = [
  'ORIGINATING_PHYSICIAN',
  'ORIGINATING_COORDINATOR',
  'RECEIVING_COORDINATOR',
  'PATIENT',
]

/** The role of the person for referrals, or null when their roles have no access (ADMIN, SUPERVISOR). */
export function referralRole(roles: string[]): ReferralRole | null {
  return referralRoles.find((role) => roles.includes(role)) ?? null
}

export type ReferralAction = 'receive' | 'accept' | 'return' | 'resubmit' | 'close'

interface ReferralFacts {
  status: ReferralStatus
  originFacilityId: string
  destinationFacilityId: string
}

/** Only a physician sends referrals. */
export function canSubmit(role: ReferralRole | null) {
  return role === 'ORIGINATING_PHYSICIAN'
}

/** The actions of the transition table of the contract that this person may take now. */
export function actionsFor(
  role: ReferralRole | null,
  referral: ReferralFacts,
  session: Pick<Session, 'facilityId'>,
): ReferralAction[] {
  const atDestination = session.facilityId === referral.destinationFacilityId
  const atOrigin = session.facilityId === referral.originFacilityId
  if (role === 'RECEIVING_COORDINATOR' && atDestination) {
    if (referral.status === 'SUBMITTED') return ['receive']
    if (referral.status === 'RECEIVED') return ['accept', 'return']
  }
  if (role === 'ORIGINATING_PHYSICIAN' && atOrigin && referral.status === 'RETURNED') return ['resubmit']
  if (role === 'ORIGINATING_COORDINATOR' && atOrigin && referral.status === 'ACCEPTED') return ['close']
  return []
}
