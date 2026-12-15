// The same rules as the contract of MS-02. The service checks them again; these only tell the
// person what is wrong before the request leaves. Each function returns an English message (the
// screens translate it) or null when the value is fine.

const FACILITY_ID = /^[a-z0-9]+(-[a-z0-9]+)*$/

/** Lowercase letters, digits and hyphens, 3 to 40 characters, such as hospital-b. */
export function validateFacilityId(value: string): string | null {
  const id = value.trim()
  if (!id) return 'This field is required'
  if (id.length < 3 || id.length > 40) return 'Use 3 to 40 characters'
  return FACILITY_ID.test(id) ? null : 'Use lowercase letters, digits and hyphens, for example hospital-b'
}

/** Name of a facility: 1 to 120 characters. */
export function validateFacilityName(value: string): string | null {
  const name = value.trim()
  if (!name) return 'This field is required'
  return name.length <= 120 ? null : 'Use at most 120 characters'
}

/** Network of a facility: 1 to 40 characters. Facilities with the same value share a network. */
export function validateNetworkId(value: string): string | null {
  const network = value.trim()
  if (!network) return 'This field is required'
  return network.length <= 40 ? null : 'Use at most 40 characters'
}
