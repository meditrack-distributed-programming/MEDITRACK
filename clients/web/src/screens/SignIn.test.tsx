import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { renderIn, stubFetch, tokenWith } from '../test/helpers'
import { SignIn } from './SignIn'

// The Keystore of Android, outside the app: an empty store
vi.mock('@aparajita/capacitor-secure-storage', () => ({
  SecureStorage: { set: vi.fn(async () => {}), get: vi.fn(async () => null), remove: vi.fn(async () => {}) },
}))

function renderSignIn(language: 'en' | 'es' = 'en') {
  const onSignedIn = vi.fn()
  renderIn(<SignIn expired={false} onSignedIn={onSignedIn} onRegister={vi.fn()} onHome={vi.fn()} />, language)
  return onSignedIn
}

async function signInAs(username: string, password: string) {
  await userEvent.type(screen.getByLabelText('Username'), username)
  await userEvent.type(screen.getByLabelText('Password'), password)
  await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
}

describe('sign-in screen of the desktop app', () => {
  it('sends the form to Keycloak through the main process, never from the page', async () => {
    const desktop = {
      // Keycloak refuses the first try (null) and accepts the second one
      signIn: vi.fn()
        .mockResolvedValueOnce(null)
        .mockResolvedValueOnce({ access_token: tokenWith(['PHYSICIAN'], 'Carlos Andrade'), expires_in: 900 }),
      renew: vi.fn(),
      signOut: vi.fn(),
    }
    vi.stubGlobal('meditrackDesktop', desktop)
    const fetch = stubFetch()
    const onSignedIn = renderSignIn()

    await signInAs('physician01', 'wrong-password')
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid credentials')
    expect(screen.getByLabelText('Password')).toHaveValue('')

    await userEvent.type(screen.getByLabelText('Password'), 'Synthetic-Pass-2026')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    await waitFor(() => expect(onSignedIn).toHaveBeenCalledOnce())
    expect(desktop.signIn).toHaveBeenLastCalledWith('physician01', 'Synthetic-Pass-2026')
    expect(onSignedIn.mock.calls[0][0]).toMatchObject({ name: 'Carlos Andrade', roles: ['PHYSICIAN'] })
    // The page calls neither Keycloak nor MS-01: the main process does
    expect(fetch).not.toHaveBeenCalled()
  })
})

// The mobile app sends the form to MS-01 until it moves to Keycloak (MED-333); the browser leaves
// for the Keycloak page instead (oidc.test.ts)
describe('sign-in screen of the mobile app', () => {
  beforeEach(() => {
    vi.stubGlobal('Capacitor', { isNativePlatform: () => true })
  })

  it('asks for both fields without calling the service', async () => {
    const fetch = stubFetch()
    renderSignIn()
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(screen.getAllByText('This field is required')).toHaveLength(2)
    expect(fetch).not.toHaveBeenCalled()
  })

  it('signs in and keeps the roles of the token, in memory only', async () => {
    const fetch = stubFetch([200, { access_token: tokenWith(['PATIENT'], 'Ana Pérez'), token_type: 'Bearer', expires_in: 900 }])
    const onSignedIn = renderSignIn()
    await signInAs('Paciente1', 'Synthetic-Pass-2026')

    await waitFor(() => expect(onSignedIn).toHaveBeenCalledOnce())
    expect(onSignedIn.mock.calls[0][0]).toMatchObject({ username: 'paciente1', name: 'Ana Pérez', roles: ['PATIENT'] })
    expect(JSON.parse(fetch.mock.calls[0][1].body)).toEqual({ username: 'Paciente1', password: 'Synthetic-Pass-2026' })
    expect(localStorage.length).toBeLessThanOrEqual(1)
    expect(JSON.stringify({ ...localStorage })).not.toContain('Synthetic-Pass-2026')
  })

  it('shows one generic message for wrong credentials and clears the password', async () => {
    stubFetch([401, { status: 401, detail: 'Invalid credentials' }])
    const onSignedIn = renderSignIn()
    await signInAs('paciente1', 'wrong-password')

    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid credentials')
    expect(screen.getByLabelText('Password')).toHaveValue('')
    expect(onSignedIn).not.toHaveBeenCalled()
  })

  it('tells when the service is down, in Spanish too', async () => {
    stubFetch([503, { status: 503, detail: 'Sign-in is temporarily unavailable' }])
    renderSignIn('es')
    await userEvent.type(screen.getByLabelText('Usuario'), 'paciente1')
    await userEvent.type(screen.getByLabelText('Contraseña'), 'Synthetic-Pass-2026')
    await userEvent.click(screen.getByRole('button', { name: 'Iniciar sesión' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('El servicio no está disponible')
  })
})
