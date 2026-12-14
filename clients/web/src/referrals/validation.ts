// The same rules as the contract of MS-03. The service checks them again; these only tell the
// person what is wrong before the request leaves. Each function returns an English message (the
// screens translate it) or null when the value is fine.

const PATIENT_ID = /^PAT-[A-Z]{3}-[0-9]{4}$/
const AUTHORIZATION_CODE = /^[A-Z0-9-]{6,20}$/

export function validatePatientId(value: string): string | null {
  if (!value.trim()) return 'This field is required'
  return PATIENT_ID.test(value.trim()) ? null : 'Use the synthetic code, for example PAT-SYN-0001'
}

export function validateAuthorizationCode(value: string): string | null {
  return AUTHORIZATION_CODE.test(value.trim()) ? null : 'Use 6 to 20 capital letters, digits or hyphens'
}

/** Summary of a referral and reason of a return: 1 to 500 characters. */
export function validateSummary(value: string): string | null {
  const text = value.trim()
  if (!text) return 'This field is required'
  return text.length <= 500 ? null : 'Use at most 500 characters'
}
