import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { renderIn, stubFetch } from '../test/helpers'
import { facilityNamer } from './helpers'
import { ReferralDetail } from './ReferralDetail'
import { detail, facilities, sessionOf } from './SampleReferrals'
import type { ReferralRole } from './types'

function renderDetail(role: ReferralRole, facilityId: string | null) {
  const onChanged = vi.fn()
  renderIn(
    <ReferralDetail
      session={sessionOf(role, facilityId)}
      role={role}
      id={detail.id}
      facilities={facilities}
      facilityName={facilityNamer(facilities)}
      onChanged={onChanged}
      onClose={vi.fn()}
      onExpired={vi.fn()}
    />,
  )
  return onChanged
}

describe('detail of a referral', () => {
  it('lets the receiving coordinator accept and shows the new state from the answer', async () => {
    const fetch = stubFetch(
      [200, detail],
      [200, { ...detail, status: 'ACCEPTED', history: [...detail.history, { ...detail.history[1], action: 'ACCEPTED', toStatus: 'ACCEPTED' }] }],
    )
    const onChanged = renderDetail('RECEIVING_COORDINATOR', 'hospital-b')

    expect(await screen.findByRole('heading', { level: 2, name: 'Center A → Hospital B' })).toBeInTheDocument()
    expect(screen.getByText('Suspected fracture of the left tibia')).toBeInTheDocument()
    expect(screen.getAllByRole('listitem')).toHaveLength(2)
    await userEvent.click(screen.getByRole('button', { name: 'Accept' }))

    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(3))
    expect(fetch.mock.calls[1][0]).toContain(`/api/v1/referrals/${detail.id}/accept`)
    expect(fetch.mock.calls[1][1].method).toBe('POST')
    expect(onChanged).toHaveBeenCalledOnce()
    // ACCEPTED has no action for this role
    expect(screen.queryByRole('button', { name: 'Accept' })).not.toBeInTheDocument()
  })

  it('asks for the reason before returning a referral and sends it', async () => {
    const fetch = stubFetch([200, detail], [200, { ...detail, status: 'RETURNED' }])
    renderDetail('RECEIVING_COORDINATOR', 'hospital-b')

    await userEvent.click(await screen.findByRole('button', { name: 'Return for correction' }))
    await userEvent.click(screen.getByRole('button', { name: 'Return referral' }))
    expect(await screen.findByText('This field is required')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledTimes(1)

    await userEvent.type(screen.getByLabelText('What must the origin correct?'), 'The authorization code is missing the year')
    await userEvent.click(screen.getByRole('button', { name: 'Return referral' }))
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(2))
    expect(fetch.mock.calls[1][0]).toContain('/return')
    expect(JSON.parse(fetch.mock.calls[1][1].body)).toEqual({ reason: 'The authorization code is missing the year' })
  })

  it('keeps the screen when an answer comes without the timeline', async () => {
    stubFetch([200, detail], [200, { ...detail, status: 'ACCEPTED', history: undefined }])
    renderDetail('RECEIVING_COORDINATOR', 'hospital-b')

    await userEvent.click(await screen.findByRole('button', { name: 'Accept' }))

    // The page is still there, with the new status and an empty timeline
    expect(await screen.findByRole('heading', { level: 2, name: 'Center A → Hospital B' })).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Accept' })).not.toBeInTheDocument())
    expect(screen.queryAllByRole('listitem')).toHaveLength(0)
  })

  it('gives a patient no actions and no summary', async () => {
    stubFetch([200, { ...detail, summary: undefined }])
    renderDetail('PATIENT', null)
    expect(await screen.findByRole('heading', { level: 2, name: 'Center A → Hospital B' })).toBeInTheDocument()
    expect(screen.queryByText(/tibia/)).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Accept|Confirm receipt|Close referral/ })).not.toBeInTheDocument()
  })

  it('tells the person when another user changed the referral first', async () => {
    stubFetch([200, detail], [409, { status: 409, detail: 'The referral is in status ACCEPTED and cannot be accepted' }])
    renderDetail('RECEIVING_COORDINATOR', 'hospital-b')

    await userEvent.click(await screen.findByRole('button', { name: 'Accept' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('The referral changed in the meantime')
    // The buttons come back so the person can open it again
    expect(screen.getByRole('button', { name: 'Accept' })).toBeEnabled()
  })
})
