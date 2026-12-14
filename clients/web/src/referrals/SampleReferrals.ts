import type { Facility, ReferralDetail, Referral } from './types'
import type { Session } from '../session'

// Data of the tests of the referral screens

export const facilities: Facility[] = [
  { id: 'center-a', name: 'Center A', networkId: 'network-north', careLevel: 'PRIMARY', traumatologyEnabled: false, active: true },
  { id: 'hospital-b', name: 'Hospital B', networkId: 'network-north', careLevel: 'SECONDARY', traumatologyEnabled: true, active: true },
  { id: 'hospital-c', name: 'Hospital C', networkId: 'network-south', careLevel: 'TERTIARY', traumatologyEnabled: true, active: true },
]

export function sessionOf(role: string, facilityId: string | null, patientId: string | null = null): Session {
  return {
    token: 'token-1',
    username: 'user1',
    name: 'Test User',
    roles: [role],
    facilityId,
    patientId,
    expiresAt: Date.now() + 900_000,
  }
}

export const referral: Referral = {
  id: '3f6b1c1e-5b0e-4a8e-9d6e-0f6b2a7d9c11',
  patientId: 'PAT-SYN-0001',
  originFacilityId: 'center-a',
  destinationFacilityId: 'hospital-b',
  referralType: 'INTERNAL',
  summary: 'Suspected fracture of the left tibia',
  status: 'RECEIVED',
  version: 1,
  physicianSubject: 'physician-1',
  submittedAt: '2026-12-13T10:00:00Z',
  updatedAt: '2026-12-13T11:00:00Z',
  receiptDeadline: '2026-12-14T10:00:00Z',
}

export const detail: ReferralDetail = {
  ...referral,
  history: [
    { action: 'SUBMITTED', toStatus: 'SUBMITTED', version: 1, actorSubject: 'physician-1', actorRole: 'ORIGINATING_PHYSICIAN', facilityId: 'center-a', occurredAt: '2026-12-13T10:00:00Z' },
    { action: 'RECEIVED', fromStatus: 'SUBMITTED', toStatus: 'RECEIVED', version: 1, actorSubject: 'coordinator-1', actorRole: 'RECEIVING_COORDINATOR', facilityId: 'hospital-b', occurredAt: '2026-12-13T11:00:00Z' },
  ],
}
