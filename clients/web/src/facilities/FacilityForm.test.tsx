import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { sessionOf } from '../referrals/SampleReferrals'
import { renderIn, stubFetch } from '../test/helpers'
import { FacilityDetail } from './FacilityDetail'
import { FacilityForm } from './FacilityForm'
import type { Facility } from './types'

const hospitalB: Facility = {
  id: 'hospital-b', name: 'Hospital B', networkId: 'network-north',
  careLevel: 'SECONDARY', traumatologyEnabled: true, active: true,
}
const admin = sessionOf('ADMIN', null)
const bodyOf = (call: unknown[]) => JSON.parse((call[1] as RequestInit).body as string)

afterEach(() => vi.unstubAllGlobals())

describe('the administrator changes the catalog', () => {
  it('checks the new facility before sending it and explains a repeated id', async () => {
    const fetch = stubFetch([409, {}])
    const onSaved = vi.fn()
    renderIn(<FacilityForm session={admin} onSaved={onSaved} onClose={vi.fn()} onExpired={vi.fn()} />)

    await userEvent.type(screen.getByLabelText('Facility id'), 'Clinic E!')
    await userEvent.click(screen.getByRole('button', { name: 'Create facility' }))
    expect(fetch).not.toHaveBeenCalled()

    await userEvent.clear(screen.getByLabelText('Facility id'))
    await userEvent.type(screen.getByLabelText('Facility id'), 'clinic-e')
    await userEvent.type(screen.getByLabelText('Name'), 'Clinic E')
    await userEvent.type(screen.getByLabelText('Network'), 'network-south')
    await userEvent.selectOptions(screen.getByLabelText('Care level'), 'PRIMARY')
    await userEvent.selectOptions(screen.getByLabelText('Traumatology'), 'no')
    await userEvent.click(screen.getByRole('button', { name: 'Create facility' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('A facility with that id already exists.')
    expect(fetch.mock.calls[0][1].method).toBe('POST')
    expect(bodyOf(fetch.mock.calls[0])).toEqual({
      id: 'clinic-e', name: 'Clinic E', networkId: 'network-south', careLevel: 'PRIMARY', traumatologyEnabled: false,
    })
    expect(onSaved).not.toHaveBeenCalled()
  })

  it('edits without touching the id and sends only the field that changed', async () => {
    const renamed = { ...hospitalB, name: 'Hospital B North' }
    const fetch = stubFetch([200, renamed])
    const onSaved = vi.fn()
    renderIn(<FacilityForm session={admin} facility={hospitalB} onSaved={onSaved} onClose={vi.fn()} onExpired={vi.fn()} />)

    expect(screen.getByLabelText('Facility id')).toBeDisabled()
    await userEvent.type(screen.getByLabelText('Name'), ' North')
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }))

    await vi.waitFor(() => expect(onSaved).toHaveBeenCalledWith(renamed))
    expect(fetch.mock.calls[0][0]).toContain('/api/v1/facilities/hospital-b')
    expect(fetch.mock.calls[0][1].method).toBe('PATCH')
    expect(bodyOf(fetch.mock.calls[0])).toEqual({ name: 'Hospital B North' })
  })

  it('asks before deactivating, and other roles see no actions', async () => {
    const fetch = stubFetch([200, { ...hospitalB, active: false }])
    const onChanged = vi.fn()
    const view = renderIn(
      <FacilityDetail session={admin} facility={hospitalB} canChange onEdit={vi.fn()}
        onChanged={onChanged} onClose={vi.fn()} onExpired={vi.fn()} />,
    )

    await userEvent.click(screen.getByRole('button', { name: 'Deactivate' }))
    expect(screen.getByRole('heading', { name: 'Deactivate Hospital B?' })).toBeInTheDocument()
    expect(fetch).not.toHaveBeenCalled()
    await userEvent.click(screen.getByRole('button', { name: 'Deactivate' }))

    await vi.waitFor(() => expect(onChanged).toHaveBeenCalledWith({ ...hospitalB, active: false }))
    expect(bodyOf(fetch.mock.calls[0])).toEqual({ active: false })

    view.unmount()
    renderIn(
      <FacilityDetail session={sessionOf('PHYSICIAN', 'center-a')} facility={hospitalB} canChange={false}
        onEdit={vi.fn()} onChanged={vi.fn()} onClose={vi.fn()} onExpired={vi.fn()} />,
    )
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Deactivate' })).not.toBeInTheDocument()
  })
})
