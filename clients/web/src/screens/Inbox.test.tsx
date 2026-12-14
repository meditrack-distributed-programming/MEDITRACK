import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Notice } from '../api'
import { renderIn, stubFetch } from '../test/helpers'
import { Inbox } from './Inbox'

const session = {
  token: 'token-1', username: 'paciente1', name: 'Ana Torres', roles: ['PATIENT'], facilityId: null, patientId: 'PAT-SYN-0001', expiresAt: Date.now() + 900_000,
}
const welcome: Notice = {
  id: '01a22efa-2956-7730-bfa5-4b5adfaccffb',
  type: 'WELCOME',
  title: 'Welcome to MediTrack',
  message: 'Your account is active. You can now sign in.',
  created_at: '2026-12-01T00:21:16.246Z',
  read_at: null,
}

function renderInbox() {
  const onExpired = vi.fn()
  renderIn(<Inbox session={session} onSignOut={vi.fn()} onExpired={onExpired} onNavigate={vi.fn()} />)
  return onExpired
}

describe('notification inbox', () => {
  it('lists the notices with the token and marks one as read when opened', async () => {
    const fetch = stubFetch(
      [200, { items: [welcome], next_cursor: null }],
      [200, { ...welcome, read_at: '2026-12-01T00:30:00Z' }],
    )
    renderInbox()

    const item = await screen.findByRole('button', { name: /Welcome to MediTrack/ })
    expect(item).toHaveTextContent('Unread')
    expect(screen.getByText('Patient')).toBeInTheDocument()
    expect(screen.getByText('Ana Torres')).toBeInTheDocument()
    expect(screen.getByText('@paciente1')).toBeInTheDocument()
    expect(screen.getByLabelText('1 unread')).toHaveTextContent('1')
    expect(fetch.mock.calls[0][0]).toContain('/api/v1/notifications?limit=20')
    expect(fetch.mock.calls[0][1].headers).toEqual({ Authorization: 'Bearer token-1' })

    await userEvent.click(item)
    expect(await screen.findByRole('heading', { level: 2, name: 'Welcome to MediTrack' })).toBeInTheDocument()
    await waitFor(() => expect(item).not.toHaveTextContent('Unread'))
    expect(fetch.mock.calls[1][0]).toContain(`/api/v1/notifications/${welcome.id}/read`)
    expect(fetch.mock.calls[1][1].method).toBe('PATCH')
  })

  it('loads the next page with the cursor', async () => {
    const second = { ...welcome, id: '01a22efa-0000-7000-8000-000000000002', title: 'Second notice', read_at: '2026-11-30T10:00:00Z' }
    const fetch = stubFetch(
      [200, { items: [welcome], next_cursor: welcome.id }],
      [200, { items: [second], next_cursor: null }],
    )
    renderInbox()

    await userEvent.click(await screen.findByRole('button', { name: 'Load more' }))
    expect(await screen.findByText('Second notice')).toBeInTheDocument()
    expect(fetch.mock.calls[1][0]).toContain(`cursor=${welcome.id}`)
    expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument()
  })

  it('shows the empty state', async () => {
    stubFetch([200, { items: [], next_cursor: null }])
    renderInbox()
    expect(await screen.findByText('You have no notifications yet')).toBeInTheDocument()
  })

  it('offers to try again when the service fails', async () => {
    stubFetch([503, { status: 503, detail: 'Notice store unavailable' }], [200, { items: [welcome], next_cursor: null }])
    renderInbox()

    expect(await screen.findByText('We could not load your notifications.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('Welcome to MediTrack')).toBeInTheDocument()
  })

  it('ends the session when the token is no longer valid', async () => {
    stubFetch([401, {}])
    const onExpired = renderInbox()
    await waitFor(() => expect(onExpired).toHaveBeenCalledOnce())
  })
})
