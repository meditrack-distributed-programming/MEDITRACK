import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { AuditPage } from '../audit/api'
import { sessionOf } from '../referrals/SampleReferrals'
import { renderIn, stubFetch } from '../test/helpers'
import { AuditTrail } from './AuditTrail'

const referralId = '0b7f3c1e-2a4d-4e6f-9a8b-1c2d3e4f5a6b'

const trail: AuditPage = {
  items: [
    { eventId: 'e1', occurredAt: '2026-12-31T15:00:00Z', sourceService: 'ms03', action: 'REFERRAL_SUBMITTED', resourceType: 'referral', resourceId: referralId, actorSubject: 'sub-physician', actorRole: 'ORIGINATING_PHYSICIAN', correlationId: 'req-1' },
    { eventId: 'e2', occurredAt: '2026-12-31T15:05:00Z', sourceService: 'ms03', action: 'REFERRAL_RECEIVED', resourceType: 'referral', resourceId: referralId, actorSubject: 'sub-receiver', actorRole: 'RECEIVING_COORDINATOR', correlationId: 'req-2' },
    { eventId: 'e3', occurredAt: '2027-01-01T16:00:00Z', sourceService: 'ms03', action: 'RECEIPT_OVERDUE', resourceType: 'referral', resourceId: referralId, actorSubject: 'system', actorRole: 'SYSTEM', correlationId: null },
  ],
  page: 0,
  size: 50,
  hasMore: false,
}

describe('audit trail', () => {
  it('shows the records that MS-09 returns for a referral, oldest first', async () => {
    const fetch = stubFetch([200, trail])
    renderIn(<AuditTrail session={sessionOf('AUDITOR', null)} onNavigate={vi.fn()} onSignOut={vi.fn()} onExpired={vi.fn()} />, 'es')

    await userEvent.type(screen.getByLabelText('Id de la derivación'), referralId)
    await userEvent.click(screen.getByRole('button', { name: 'Buscar' }))

    const rows = await screen.findAllByRole('row')
    // The header and the three records, in the order of the trail
    expect(rows).toHaveLength(4)
    expect(rows[1]).toHaveTextContent('Derivación enviada')
    expect(rows[1]).toHaveTextContent('Médico de origen')
    expect(rows[1]).toHaveTextContent('sub-physician')
    expect(rows[2]).toHaveTextContent('Recepción confirmada')
    expect(rows[3]).toHaveTextContent('Recepción vencida')
    expect(rows[3]).toHaveTextContent('Sistema')
    expect(screen.getByText('3 registros, del más antiguo al más reciente')).toBeInTheDocument()
    expect(fetch.mock.calls[0][0]).toContain(`/api/v1/audit?resourceId=${referralId}&page=0&size=50`)
    expect(fetch.mock.calls[0][1].headers).toEqual({ Authorization: 'Bearer token-1' })
  })

  it('refuses a value that cannot be an id without calling the service', async () => {
    const fetch = stubFetch()
    renderIn(<AuditTrail session={sessionOf('AUDITOR', null)} onNavigate={vi.fn()} onSignOut={vi.fn()} onExpired={vi.fn()} />)

    await userEvent.type(screen.getByLabelText('Referral id'), 'not an id')
    await userEvent.click(screen.getByRole('button', { name: 'Search' }))

    expect(screen.getByText('Use 1 to 64 letters, digits or hyphens')).toBeInTheDocument()
    expect(fetch).not.toHaveBeenCalled()
  })
})
