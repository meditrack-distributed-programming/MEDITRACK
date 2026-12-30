import type { Session } from '../session'

/**
 * Only a patient has a profile of their own in MS-11, found with the patient_id of the token. The
 * staff do not see the "My profile" item.
 */
export function hasOwnProfile(session: Session) {
  return session.roles.includes('PATIENT') && session.patientId !== null
}
