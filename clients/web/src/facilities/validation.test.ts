import { describe, expect, it } from 'vitest'
import { validateFacilityId, validateFacilityName, validateNetworkId } from './validation'

describe('validation of a facility, the same rules as the contract of MS-02', () => {
  it('accepts a readable code, a name and a network, and rejects what the contract rejects', () => {
    expect(validateFacilityId('hospital-b')).toBeNull()
    expect(validateFacilityId('')).toBe('This field is required')
    expect(validateFacilityId('ab')).toBe('Use 3 to 40 characters')
    expect(validateFacilityId('x'.repeat(41))).toBe('Use 3 to 40 characters')
    for (const bad of ['Hospital-B', 'hospital b', '-hospital', 'hospital-', 'hospital--b']) {
      expect(validateFacilityId(bad)).toContain('lowercase letters')
    }
    expect(validateFacilityName('Hospital B')).toBeNull()
    expect(validateFacilityName('   ')).toBe('This field is required')
    expect(validateFacilityName('x'.repeat(121))).toBe('Use at most 120 characters')
    expect(validateNetworkId('network-north')).toBeNull()
    expect(validateNetworkId('x'.repeat(41))).toBe('Use at most 40 characters')
  })
})
