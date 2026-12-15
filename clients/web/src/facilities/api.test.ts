import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api'
import { stubFetch } from '../test/helpers'
import { createFacility, facilityErrorMessage, listFacilityCatalog, updateFacility } from './api'

const hospital = {
  id: 'hospital-b',
  name: 'Hospital B',
  networkId: 'network-north',
  careLevel: 'SECONDARY',
  traumatologyEnabled: true,
  active: true,
}

afterEach(() => vi.unstubAllGlobals())

describe('client of the facility catalog (MS-02)', () => {
  it('sends the filters it was given with the token and leaves out the others', async () => {
    const fetch = stubFetch([200, { items: [hospital] }])

    const items = await listFacilityCatalog('token-1', { active: false, traumatologyEnabled: true, networkId: '' })

    expect(items).toEqual([hospital])
    expect(fetch.mock.calls[0][0]).toContain('/api/v1/facilities?active=false&traumatologyEnabled=true')
    expect(fetch.mock.calls[0][0]).not.toContain('networkId')
    expect(fetch.mock.calls[0][1].headers).toEqual({ Authorization: 'Bearer token-1' })
  })

  it('changes a facility with PATCH and only the fields that changed, and creates with POST', async () => {
    const fetch = stubFetch([200, { ...hospital, active: false }], [201, hospital])

    await updateFacility('token-1', 'hospital-b', { active: false })
    await createFacility('token-1', {
      id: 'hospital-b', name: 'Hospital B', networkId: 'network-north', careLevel: 'SECONDARY', traumatologyEnabled: true,
    })

    expect(fetch.mock.calls[0][0]).toMatch(/\/api\/v1\/facilities\/hospital-b$/)
    expect(fetch.mock.calls[0][1].method).toBe('PATCH')
    expect(fetch.mock.calls[0][1].body).toBe('{"active":false}')
    expect(fetch.mock.calls[1][1].method).toBe('POST')

    // The answers of the service become plain words: the 409 of an id that exists, the detail of a 400
    expect(facilityErrorMessage(new ApiError(409))).toBe('A facility with that id already exists.')
    expect(facilityErrorMessage(new ApiError(400, 'name must not be blank'))).toBe('name must not be blank')
    expect(facilityErrorMessage(new ApiError(403))).toBe('You are not allowed to do this.')
  })
})
