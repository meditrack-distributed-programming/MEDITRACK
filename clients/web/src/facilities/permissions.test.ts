import { describe, expect, it } from 'vitest'
import { canChangeFacilities, canSeeFacilities } from './permissions'

describe('what each role may do with the catalog of facilities', () => {
  it('lets the staff and the administrator read it, only the administrator change it, and hides it from a patient', () => {
    const staff = ['ORIGINATING_PHYSICIAN', 'ORIGINATING_COORDINATOR', 'RECEIVING_COORDINATOR', 'SUPERVISOR']
    for (const role of [...staff, 'ADMIN']) expect(canSeeFacilities([role])).toBe(true)
    for (const role of staff) expect(canChangeFacilities([role])).toBe(false)
    expect(canChangeFacilities(['ADMIN'])).toBe(true)
    expect(canSeeFacilities(['PATIENT'])).toBe(false)
    expect(canChangeFacilities(['PATIENT'])).toBe(false)
    expect(canSeeFacilities([])).toBe(false)
  })
})
