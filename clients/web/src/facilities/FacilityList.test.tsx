import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { sessionOf } from '../referrals/SampleReferrals'
import { renderIn, stubFetch } from '../test/helpers'
import { FacilityList } from './FacilityList'
import type { Facility } from './types'

const facility = (id: string, name: string, networkId: string, careLevel: Facility['careLevel'], traumatologyEnabled: boolean): Facility =>
  ({ id, name, networkId, careLevel, traumatologyEnabled, active: true })

const centerA = facility('center-a', 'Health Center A', 'network-north', 'PRIMARY', false)
const hospitalB = facility('hospital-b', 'Hospital B', 'network-north', 'SECONDARY', true)
const hospitalC = facility('hospital-c', 'Hospital C', 'network-south', 'TERTIARY', true)
const clinicD = facility('clinic-d', 'Clinic D', 'network-south', 'PRIMARY', false)
const catalog = [centerA, hospitalB, hospitalC, clinicD]

function renderList() {
  const handlers = { onSelect: vi.fn(), onExpired: vi.fn() }
  renderIn(<FacilityList session={sessionOf('ADMIN', null)} selectedId={null} {...handlers} />)
  return handlers
}

afterEach(() => vi.unstubAllGlobals())

describe('catalog of facilities with search and filters', () => {
  it('reads the active facilities with the token and narrows them by search, network and traumatology', async () => {
    const fetch = stubFetch([200, { items: catalog }])
    const { onSelect } = renderList()

    await screen.findByText('Hospital B')
    expect(fetch.mock.calls[0][0]).toContain('/api/v1/facilities?active=true')
    expect(fetch.mock.calls[0][1].headers).toEqual({ Authorization: 'Bearer token-1' })
    expect(screen.getByRole('status')).toHaveTextContent('4 facilities')
    expect(screen.getByText('Tertiary · Traumatology')).toBeInTheDocument()

    // The search looks at the name and at the id
    await userEvent.type(screen.getByLabelText('Search facilities'), 'hosp')
    expect(screen.getByRole('status')).toHaveTextContent('2 facilities')
    await userEvent.selectOptions(screen.getByLabelText('Network'), 'network-north')
    expect(screen.getByRole('status')).toHaveTextContent('1 facility')
    expect(screen.queryByText('Hospital C')).not.toBeInTheDocument()

    await userEvent.clear(screen.getByLabelText('Search facilities'))
    await userEvent.selectOptions(screen.getByLabelText('Traumatology'), 'no')
    expect(screen.getByText('Health Center A')).toBeInTheDocument()
    expect(screen.queryByText('Hospital B')).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: /Health Center A/ }))
    expect(onSelect).toHaveBeenCalledWith(centerA)
    expect(fetch).toHaveBeenCalledTimes(1)
  })

  it('offers a retry when the service fails and reads the inactive ones only when asked', async () => {
    const inactive = { ...clinicD, active: false }
    const fetch = stubFetch([503, {}], [200, { items: [hospitalB] }], [200, { items: [inactive] }])
    renderList()

    expect(await screen.findByRole('alert')).toHaveTextContent('We could not load the facilities.')
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await screen.findByText('Hospital B')

    await userEvent.selectOptions(screen.getByLabelText('Status'), 'inactive')
    await screen.findByText('Clinic D')
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(3))
    expect(fetch.mock.calls[2][0]).toContain('/api/v1/facilities?active=false')
    expect(screen.getByText('Inactive', { selector: '.status' })).toBeInTheDocument()
  })
})
