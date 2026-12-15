import { screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { sessionOf } from './referrals/SampleReferrals'
import { Shell } from './Shell'
import { renderIn } from './test/helpers'

function menuOf(role: string) {
  renderIn(
    <Shell session={sessionOf(role, null)} view="inbox" onNavigate={vi.fn()} onSignOut={vi.fn()}>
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
})
