import { screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import type { PatientProfile } from '../patients/api'
import { sessionOf } from '../referrals/SampleReferrals'
import { renderIn, stubFetch } from '../test/helpers'
import { Profile } from './Profile'

const daniela: PatientProfile = {
  patientId: 'PAT-SYN-0001',
  nationalId: '9900000001',
  givenNames: 'Daniela',
  surnames: 'Guerrero',
  birthDate: '1990-03-14',
  sex: 'FEMALE',
  phone: '0990000001',
  email: 'patient01@example.org',
  address: null,
  homeFacilityId: 'center-a',
  status: 'ACTIVE',
}

describe('my profile', () => {
  it('shows the profile that MS-11 returns for the patient of the token', async () => {
    const fetch = stubFetch(
      [200, daniela],
      [200, { id: 'center-a', name: 'Health Center A', networkId: 'network-north', careLevel: 'PRIMARY', traumatologyEnabled: false, active: true }],
    )
    renderIn(
      <Profile session={sessionOf('PATIENT', null, 'PAT-SYN-0001')} onNavigate={vi.fn()} onSignOut={vi.fn()} onExpired={vi.fn()} />,
      'es',
    )

    expect(await screen.findByRole('heading', { level: 2, name: 'Daniela Guerrero' })).toBeInTheDocument()
    expect(screen.getByText('9900000001')).toBeInTheDocument()
    expect(screen.getByText('14 de marzo de 1990')).toBeInTheDocument()
    expect(screen.getByText('Femenino')).toBeInTheDocument()
    // A field the registry does not have is shown as such, not left empty
    expect(screen.getByText('No registrado')).toBeInTheDocument()
    expect(await screen.findByText('Health Center A')).toBeInTheDocument()
    expect(fetch.mock.calls[0][0]).toContain('/api/v1/patients/PAT-SYN-0001')
    expect(fetch.mock.calls[0][1].headers).toEqual({ Authorization: 'Bearer token-1' })
  })
})
