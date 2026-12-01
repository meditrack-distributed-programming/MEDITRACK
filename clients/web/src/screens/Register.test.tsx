import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { renderIn, stubFetch } from '../test/helpers'
import { Register } from './Register'

function renderRegister() {
  const onRegistered = vi.fn()
  renderIn(<Register onRegistered={onRegistered} onSignIn={vi.fn()} onHome={vi.fn()} />)
  return onRegistered
}

async function fill(values: { username: string; email: string; password: string; confirm: string }) {
  await userEvent.type(screen.getByLabelText('Given name'), 'Ana')
  await userEvent.type(screen.getByLabelText('Surname'), 'Torres')
  await userEvent.type(screen.getByLabelText('Username'), values.username)
  await userEvent.type(screen.getByLabelText('Email'), values.email)
  await userEvent.type(screen.getByLabelText('Password'), values.password)
  await userEvent.type(screen.getByLabelText('Confirm password'), values.confirm)
  await userEvent.click(screen.getByRole('button', { name: 'Create account' }))
}

const valid = {
  username: 'Paciente9',
  email: 'someone+paciente9@example.com',
  password: 'Synthetic-Pass-2026',
  confirm: 'Synthetic-Pass-2026',
}

describe('registration screen', () => {
  it('registers a patient with the user name in lowercase', async () => {
    const fetch = stubFetch([201, { username: 'paciente9', status: 'PENDING_VERIFICATION' }])
    const onRegistered = renderRegister()
    await fill(valid)

    await waitFor(() => expect(onRegistered).toHaveBeenCalledWith('someone+paciente9@example.com'))
    expect(JSON.parse(fetch.mock.calls[0][1].body)).toEqual({
      username: 'paciente9', password: 'Synthetic-Pass-2026', email: 'someone+paciente9@example.com',
      given_name: 'Ana', family_name: 'Torres',
    })
  })

  it('checks the form before calling the service', async () => {
    const fetch = stubFetch()
    renderRegister()
    await fill({ username: 'p', email: 'not-an-email', password: 'short', confirm: 'other' })

    expect(screen.getByText('The username does not have the required format')).toBeInTheDocument()
    expect(screen.getByText('Enter a valid email address')).toBeInTheDocument()
    expect(screen.getByText('The password does not meet the password policy')).toBeInTheDocument()
    expect(screen.getByText('Passwords do not match')).toBeInTheDocument()
    expect(fetch).not.toHaveBeenCalled()
  })

  it('shows that a user name is taken (409)', async () => {
    stubFetch([409, { status: 409, detail: 'Username not available' }])
    const onRegistered = renderRegister()
    await fill(valid)

    expect(await screen.findByText('Username not available')).toBeInTheDocument()
    expect(onRegistered).not.toHaveBeenCalled()
  })

  it('shows a password refused by the directory (400)', async () => {
    stubFetch([400, { status: 400, detail: 'The password does not meet the password policy' }])
    renderRegister()
    await fill(valid)

    expect(await screen.findByText('The password does not meet the password policy')).toBeInTheDocument()
  })
})
