import { describe, expect, it } from 'vitest'
import { actionsFor, canSubmit, referralRole } from './permissions'
import type { ReferralStatus } from './types'

const referral = (status: ReferralStatus) => ({ status, originFacilityId: 'center-a', destinationFacilityId: 'hospital-b' })
const at = (facilityId: string | null) => ({ facilityId })

describe('what each role may do with a referral', () => {
  it('follows the transition table of the contract', () => {
    expect(actionsFor('RECEIVING_COORDINATOR', referral('SUBMITTED'), at('hospital-b'))).toEqual(['receive'])
    expect(actionsFor('RECEIVING_COORDINATOR', referral('RECEIVED'), at('hospital-b'))).toEqual(['accept', 'return'])
    expect(actionsFor('ORIGINATING_PHYSICIAN', referral('RETURNED'), at('center-a'))).toEqual(['resubmit'])
    expect(actionsFor('ORIGINATING_COORDINATOR', referral('ACCEPTED'), at('center-a'))).toEqual(['close'])
    // CLOSED is final and the patient only reads
    for (const role of ['RECEIVING_COORDINATOR', 'ORIGINATING_PHYSICIAN', 'ORIGINATING_COORDINATOR', 'PATIENT'] as const) {
      expect(actionsFor(role, referral('CLOSED'), at('hospital-b'))).toEqual([])
    }
    expect(actionsFor('PATIENT', referral('RECEIVED'), at(null))).toEqual([])
  })

  it('offers nothing to a coordinator of another facility or to the wrong role', () => {
    expect(actionsFor('RECEIVING_COORDINATOR', referral('SUBMITTED'), at('hospital-c'))).toEqual([])
    expect(actionsFor('ORIGINATING_COORDINATOR', referral('ACCEPTED'), at('hospital-b'))).toEqual([])
    expect(actionsFor('ORIGINATING_PHYSICIAN', referral('SUBMITTED'), at('center-a'))).toEqual([])
    expect(actionsFor(null, referral('RECEIVED'), at('hospital-b'))).toEqual([])
  })

  it('gives referrals only to the four roles of the process and lets only a physician send', () => {
    expect(referralRole(['PATIENT'])).toBe('PATIENT')
    expect(referralRole(['ORIGINATING_PHYSICIAN'])).toBe('ORIGINATING_PHYSICIAN')
    expect(referralRole(['SUPERVISOR'])).toBeNull()
    expect(referralRole(['ADMIN'])).toBeNull()
    expect(canSubmit('ORIGINATING_PHYSICIAN')).toBe(true)
    expect(canSubmit('RECEIVING_COORDINATOR')).toBe(false)
    expect(canSubmit(null)).toBe(false)
  })
})
