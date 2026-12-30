import { ApiError, bearer, call } from '../api'
import { patientsUrl } from '../config'

/** The administrative profile that MS-11 keeps (schema Patient of its openapi.yaml). */
export interface PatientProfile {
  patientId: string
  nationalId: string
  givenNames: string
  surnames: string
  /** ISO date, for example 1990-03-14 */
  birthDate: string
  sex: 'FEMALE' | 'MALE'
  phone: string | null
  email: string | null
  address: string | null
  homeFacilityId: string
  status: 'ACTIVE' | 'INACTIVE'
}

/** The profile of a patient. MS-11 lets a patient read only their own (another id answers 403). */
export function getPatientProfile(token: string, patientId: string) {
  return call<PatientProfile>(`${patientsUrl}/api/v1/patients/${encodeURIComponent(patientId)}`, {
    headers: bearer(token),
  })
}

/** The text for a failed call, in English: the screen translates it. */
export function profileErrorMessage(error: unknown): string {
  const status = error instanceof ApiError ? error.status : 0
  if (status === 0) return "We can't reach MediTrack. Check your connection and try again."
  if (status === 404) return 'Your profile is not in the patient registry yet.'
  if (status === 503) return 'The service is temporarily unavailable. Please try again in a few minutes.'
  return 'We could not load your profile.'
}
