import { afterEach, describe, expect, it, vi } from 'vitest'
import { challengeOf, readAnswer, signInUrl } from './oidc'

afterEach(() => {
  sessionStorage.clear()
  vi.unstubAllGlobals()
})

describe('sign-in with Keycloak (PKCE)', () => {
  it('hashes the verifier with S256 as in the example of RFC 7636', async () => {
    // RFC 7636, appendix B
    expect(await challengeOf('dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk')).toBe(
      'E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM',
    )
  })

  it('gives the same challenge on a plain http page, where the browser has no crypto.subtle', async () => {
    // One block, two blocks (more than 55 bytes) and empty
    const verifiers = ['dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk', 'v'.repeat(128), '']
    const expected = await Promise.all(verifiers.map(challengeOf))

    vi.stubGlobal('crypto', { getRandomValues: crypto.getRandomValues.bind(crypto) })
    expect(crypto.subtle).toBeUndefined()
    expect(await Promise.all(verifiers.map(challengeOf))).toEqual(expected)
  })

  it('sends only the challenge and a state; the verifier stays in the tab', async () => {
    const address = new URL(await signInUrl(true))
    const query = address.searchParams
    const pending = JSON.parse(sessionStorage.getItem('meditrack.oidc.pending')!)

    expect(address.pathname).toBe('/realms/meditrack/protocol/openid-connect/auth')
    expect(query.get('client_id')).toBe('meditrack-web')
    expect(query.get('response_type')).toBe('code')
    expect(query.get('code_challenge_method')).toBe('S256')
    expect(query.get('code_challenge')).toBe(await challengeOf(pending.verifier))
    expect(query.get('state')).toBe(pending.state)
    expect(query.get('prompt')).toBe('none')
    expect(address.href).not.toContain(pending.verifier)
  })

  it('accepts the code only with the state this tab sent', async () => {
    const state = new URL(await signInUrl()).searchParams.get('state')
    const back = (stateBack: string) => new URL(`http://localhost:5173/?code=abc&state=${stateBack}`)

    expect(readAnswer(back('someone-else'))).toEqual({ kind: 'refused', error: 'invalid_state' })

    await signInUrl()
    const pending = JSON.parse(sessionStorage.getItem('meditrack.oidc.pending')!)
    expect(readAnswer(back(pending.state))).toEqual({ kind: 'code', code: 'abc', verifier: pending.verifier })
    // Used once: the same answer again is refused
    expect(readAnswer(back(pending.state)).kind).toBe('refused')
    expect(state).not.toBe(pending.state)
  })
})
