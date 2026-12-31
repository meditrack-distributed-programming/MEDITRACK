import { fireEvent, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { renderIn, stubFetch } from '../test/helpers'
import { Register } from './Register'

// The public catalog of MS-02 that the form reads when it opens
const catalog: [number, unknown] = [200, {
  items: [{ id: 'center-a', name: 'Health Center A', networkId: 'network-north', careLevel: 'PRIMARY', traumatologyEnabled: false, active: true }],
}]

function renderRegister() {
  const onRegistered = vi.fn()
  renderIn(<Register onRegistered={onRegistered} onSignIn={vi.fn()} onHome={vi.fn()} />)
  return onRegistered
}

async function fill(values: { nationalId: string; username: string; email: string; password: string; confirm: string }) {
  await userEvent.type(screen.getByLabelText('Given name'), 'Ana')
  await userEvent.type(screen.getByLabelText('Surname'), 'Torres')
  await userEvent.type(screen.getByLabelText('National ID'), values.nationalId)
  fireEvent.change(screen.getByLabelText('Birth date'), { target: { value: '1990-03-14' } })
  await userEvent.selectOptions(screen.getByLabelText('Sex'), 'FEMALE')
  await screen.findByRole('option', { name: 'Health Center A' })
  await userEvent.selectOptions(screen.getByLabelText('Which health center do you attend?'), 'center-a')
  await userEvent.type(screen.getByLabelText('Username'), values.username)
  await userEvent.type(screen.getByLabelText('Email'), values.email)
  await userEvent.type(screen.getByLabelText('Password'), values.password)
  await userEvent.type(screen.getByLabelText('Confirm password'), values.confirm)
  await userEvent.click(screen.getByRole('button', { name: 'Create account' }))
}

const valid = {
  nationalId: '1712345678',
  username: 'Paciente9',
  email: 'someone+paciente9@example.com',
  password: 'Synthetic-Pass-2026',
  confirm: 'Synthetic-Pass-2026',
}

describe('registration screen', () => {
  it('sends the account and the profile data, with the health center read without a token', async () => {
    const fetch = stubFetch(catalog, [201, { username: 'paciente9', status: 'PENDING_VERIFICATION' }])
    const onRegistered = renderRegister()
    await fill(valid)

    await waitFor(() => expect(onRegistered).toHaveBeenCalledWith('someone+paciente9@example.com'))
    // The catalog is public: the person is not signed in yet
    expect(fetch.mock.calls[0][0]).toContain('/api/v1/facilities?active=true')
    expect(fetch.mock.calls[0][1]?.headers).toBeUndefined()
    expect(JSON.parse(fetch.mock.calls[1][1].body)).toEqual({
      username: 'paciente9', password: 'Synthetic-Pass-2026', email: 'someone+paciente9@example.com',
      given_name: 'Ana', family_name: 'Torres',
      national_id: '1712345678', birth_date: '1990-03-14', sex: 'FEMALE', home_facility_id: 'center-a',
    })
  })

  it('checks the form, the identity card included, before calling the service', async () => {
    const fetch = stubFetch(catalog)
    renderRegister()
    await fill({ nationalId: '17123', username: 'p', email: 'not-an-email', password: 'short', confirm: 'other' })

    expect(screen.getByText('Enter the 10 digits of your identity card')).toBeInTheDocument()
    expect(screen.getByText('The username does not have the required format')).toBeInTheDocument()
    expect(screen.getByText('Enter a valid email address')).toBeInTheDocument()
    expect(screen.getByText('The password does not meet the password policy')).toBeInTheDocument()
    expect(screen.getByText('Passwords do not match')).toBeInTheDocument()
    // Only the catalog was read; nothing was sent to MS-01
    expect(fetch).toHaveBeenCalledTimes(1)
  })

  it('shows that a user name is taken (409)', async () => {
    stubFetch(catalog, [409, { status: 409, detail: 'Username not available' }])
    const onRegistered = renderRegister()
    await fill(valid)

    expect(await screen.findByText('Username not available')).toBeInTheDocument()
    expect(onRegistered).not.toHaveBeenCalled()
  })

  it('shows a password refused by the directory (400)', async () => {
    stubFetch(catalog, [400, { status: 400, detail: 'The password does not meet the password policy' }])
    renderRegister()
    await fill(valid)

    expect(await screen.findByText('The password does not meet the password policy')).toBeInTheDocument()
  })
})
