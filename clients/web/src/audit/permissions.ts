// Who may read the audit trail. MS-09 decides in the end (it answers 403 to anyone else); this
// single place keeps the menu and the screens from contradicting each other.

const readers = ['AUDITOR', 'ADMIN']

/** The auditors and the administrator read who did what; nobody else sees the trail. */
export function canSeeAuditTrail(roles: string[]) {
  return readers.some((role) => roles.includes(role))
}

/**
 * An auditor only reads the trail: they take no part in the referrals and receive no notices, so
 * the trail is their only screen.
 */
export function isOnlyAuditor(roles: string[]) {
  return roles.length > 0 && roles.every((role) => role === 'AUDITOR')
}
