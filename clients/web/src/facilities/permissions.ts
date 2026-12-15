// Who may do what with the catalog of facilities. MS-02 decides in the end (it answers 403 to a
// change that is not from an administrator); this single place keeps the screens from
// contradicting each other.

const readers = ['ORIGINATING_PHYSICIAN', 'ORIGINATING_COORDINATOR', 'RECEIVING_COORDINATOR', 'SUPERVISOR', 'ADMIN']

/** The staff and the administrator read the catalog; a patient does not see it. */
export function canSeeFacilities(roles: string[]) {
  return readers.some((role) => roles.includes(role))
}

/** Only the administrator creates, edits, activates and deactivates facilities. */
export function canChangeFacilities(roles: string[]) {
  return roles.includes('ADMIN')
}
