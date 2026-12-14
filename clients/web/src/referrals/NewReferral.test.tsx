import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { renderIn, stubFetch } from '../test/helpers'
import { NewReferral } from './NewReferral'
import { detail, facilities, sessionOf } from './SampleReferrals'

function renderForm() {
  const onCreated = vi.fn()
  renderIn(
    <NewReferral
      session={sessionOf('ORIGINATING_PHYSICIAN', 'center-a')}
      facilities={facilities}
      catalogFailed={false}
      onCreated={onCreated}
      onClose={vi.fn()}
      onExpired={vi.fn()}
    />,
  )
  return onCreated
}

describe('form to send a referral', () => {
  it('shows what is wrong without calling the service', async () => {
    const fetch = stubFetch()
    renderForm()

    await userEvent.type(screen.getByLabelText('Patient code'), 'abc')
    await userEvent.click(screen.getByRole('button', { name: 'Send referral' }))

    expect(await screen.findByText('Use the synthetic code, for example PAT-SYN-0001')).toBeInTheDocument()
    expect(screen.getAllByText('This field is required')).toHaveLength(2)
    expect(fetch).not.toHaveBeenCalled()
  })

  it('offers only facilities that can receive and sends no origin facility', async () => {
    const fetch = stubFetch([201, detail])
    const onCreated = renderForm()

    // Center A is the origin and has no traumatology: it is not a destination
    const options = screen.getAllByRole('option').map((option) => option.textContent)
    expect(options).toEqual(['Choose a facility', 'Hospital B', 'Hospital C'])

    await userEvent.type(screen.getByLabelText('Patient code'), 'pat-syn-0001')
    await userEvent.selectOptions(screen.getByLabelText('Destination'), 'hospital-b')
    await userEvent.type(screen.getByLabelText('Summary'), 'Suspected fracture')
    await userEvent.click(screen.getByRole('button', { name: 'Send referral' }))

    await waitFor(() => expect(onCreated).toHaveBeenCalledWith(detail))
    const [url, init] = fetch.mock.calls[0]
    expect(url).toMatch(/\/api\/v1\/referrals$/)
    expect(init.headers).toMatchObject({ Authorization: 'Bearer token-1' })
    expect(JSON.parse(init.body)).toEqual({
      patientId: 'PAT-SYN-0001',
      destinationFacilityId: 'hospital-b',
      summary: 'Suspected fracture',
    })
  })

  it('requires the authorization code when the destination is in another network', async () => {
    const fetch = stubFetch()
    renderForm()

    await userEvent.type(screen.getByLabelText('Patient code'), 'PAT-SYN-0001')
    await userEvent.selectOptions(screen.getByLabelText('Destination'), 'hospital-c')
    await userEvent.type(screen.getByLabelText('Summary'), 'Suspected fracture')
    expect(screen.getByLabelText('Authorization code')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Send referral' }))

    expect(await screen.findByText('This field is required')).toBeInTheDocument()
    expect(fetch).not.toHaveBeenCalled()
  })
})
