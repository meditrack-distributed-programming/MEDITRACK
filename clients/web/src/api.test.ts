import { describe, expect, it, vi } from 'vitest'
import { ApiError, refreshSession, signOut } from './api'
import { stubFetch } from './test/helpers'

describe('session calls of the browser', () => {
  it('asks for a new sign-in when there is no Keycloak session in memory', async () => {
    const fetch = stubFetch()
    await expect(refreshSession()).rejects.toEqual(new ApiError(401))
    expect(fetch).not.toHaveBeenCalled()
  })

  it('signs out through Keycloak and comes back to the web client', async () => {
    const assign = vi.fn()
    vi.stubGlobal('location', { ...window.location, origin: 'http://localhost:5173', assign })
    sessionStorage.setItem('meditrack.signed_in', 'yes')

    await signOut()

    const address = new URL(assign.mock.calls[0][0])
    expect(address.pathname).toBe('/realms/meditrack/protocol/openid-connect/logout')
    expect(address.searchParams.get('post_logout_redirect_uri')).toBe('http://localhost:5173/')
    expect(sessionStorage.getItem('meditrack.signed_in')).toBeNull()
  })
})
