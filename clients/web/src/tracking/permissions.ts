// Who sees the list of pending and overdue referrals. MS-05 decides in the end (it answers 403 to
// anyone else); this single place keeps the menu and the screen from contradicting each other.

/**
 * Only the receiving coordinators: they confirm the receipt and review the referrals that arrive at
 * their facility, so an overdue one is their work (SRS FR-028).
 */
export function canSeePendingList(roles: string[]) {
  return roles.includes('RECEIVING_COORDINATOR')
}
