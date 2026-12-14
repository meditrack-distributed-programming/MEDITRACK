import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { renderIn, stubFetch } from '../test/helpers'
import { facilityNamer } from './helpers'
import { ReferralList } from './ReferralList'
import { facilities, referral, sessionOf } from './SampleReferrals'

function renderList(role: 'ORIGINATING_PHYSICIAN' | 'PATIENT' = 'ORIGINATING_PHYSICIAN') {
  const handlers = { onSelect: vi.fn(), onNew: vi.fn(), onExpired: vi.fn() }
  renderIn(
    <ReferralList
      session={sessionOf(role, role === 'PATIENT' ? null : 'center-a')}
      role={role}
      facilityName={facilityNamer(facilities)}
      selectedId={null}
      refreshKey={0}
      {...handlers}
    />,
  )
  return handlers
}

const page = (...items: unknown[]) => [200, { items, page: 0, size: 20, totalItems: items.length }] as [number, unknown]

describe('list of referrals with the search bar', () => {
  it('reads the first page with the token and opens a referral', async () => {
    const fetch = stubFetch(page(referral))
    const { onSelect } = renderList()

    const item = await screen.findByRole('button', { name: /PAT-SYN-0001 → Hospital B/ })
    expect(item).toHaveTextContent('Received')
    expect(fetch.mock.calls[0][0]).toContain('/api/v1/referrals/search?page=0&size=20')
    expect(fetch.mock.calls[0][1].headers).toEqual({ Authorization: 'Bearer token-1' })
    await userEvent.click(item)
    expect(onSelect).toHaveBeenCalledWith(referral.id)
  })

  it('searches once after the pause in typing and filters by status', async () => {
    const fetch = stubFetch(page(referral), page(), page())
    renderList()
    await screen.findByText(/PAT-SYN-0001/)

    await userEvent.type(screen.getByLabelText('Search referrals'), 'tibia')
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(2))
    // Five keys and only one more request: the search waits for the pause
    expect(fetch.mock.calls[1][0]).toContain('q=tibia')
    expect(await screen.findByText('No referral matches your search')).toBeInTheDocument()

    await userEvent.selectOptions(screen.getByLabelText('Status'), 'ACCEPTED')
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(3))
    expect(fetch.mock.calls[2][0]).toContain('status=ACCEPTED')
    expect(fetch.mock.calls[2][0]).toContain('q=tibia')
  })

  it('shows only what a patient may see, offers no new referral and recovers from an error', async () => {
    stubFetch([503, { status: 503, code: 'READ_MODEL_UNAVAILABLE' }], page({ ...referral, summary: undefined }))
    renderList('PATIENT')

    expect(await screen.findByText('We could not load the referrals.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'New referral' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('button', { name: /Center A → Hospital B/ })).toBeInTheDocument()
    expect(screen.queryByText(/tibia/)).not.toBeInTheDocument()
  })
})
