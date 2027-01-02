import { screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { sessionOf } from './referrals/SampleReferrals'
import { Shell } from './Shell'
import { renderIn } from './test/helpers'

function menuOf(role: string, patientId: string | null = null) {
  renderIn(
    <Shell session={sessionOf(role, null, patientId)} view="inbox" onNavigate={vi.fn()} onSignOut={vi.fn()}>
      <main />
    </Shell>,
  )
  return screen.getByRole('navigation')
}

describe('side menu', () => {
  it('shows Facilities to the staff and the administrator, not to a patient', () => {
    for (const role of ['ORIGINATING_PHYSICIAN', 'RECEIVING_COORDINATOR', 'SUPERVISOR', 'ADMIN']) {
      expect(menuOf(role)).toHaveTextContent('Facilities')
      document.body.innerHTML = ''
    }
    expect(menuOf('PATIENT')).not.toHaveTextContent('Facilities')
  })

  it('shows My profile to a patient, not to the staff or the administrator', () => {
    expect(menuOf('PATIENT', 'PAT-SYN-0001')).toHaveTextContent('My profile')
    for (const role of ['ORIGINATING_PHYSICIAN', 'RECEIVING_COORDINATOR', 'SUPERVISOR', 'ADMIN']) {
      document.body.innerHTML = ''
      expect(menuOf(role)).not.toHaveTextContent('My profile')
    }
  })

  it('shows the Audit trail to the auditor and the administrator only, and no inbox to an auditor', () => {
    for (const role of ['AUDITOR', 'ADMIN']) {
      document.body.innerHTML = ''
      expect(menuOf(role)).toHaveTextContent('Audit trail')
    }
    document.body.innerHTML = ''
    expect(menuOf('AUDITOR')).not.toHaveTextContent('Inbox')
    for (const role of ['ORIGINATING_PHYSICIAN', 'RECEIVING_COORDINATOR', 'SUPERVISOR', 'PATIENT']) {
      document.body.innerHTML = ''
      expect(menuOf(role)).not.toHaveTextContent('Audit trail')
    }
  })
})
