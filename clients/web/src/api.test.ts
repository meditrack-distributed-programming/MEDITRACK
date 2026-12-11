import { describe, expect, it } from 'vitest'
import { refreshSession, signOut } from './api'
import { stubFetch, tokenWith } from './test/helpers'

// Without a content type these requests reach MS-01 as a form through AWS, and it answers 415
const asJson = {
  method: 'POST',
  credentials: 'include',
  headers: { 'Content-Type': 'application/json' },
  body: '{}',
}

describe('session calls of the browser', () => {
  it('renews the session with the cookie and a JSON body', async () => {
    const fetch = stubFetch([200, { access_token: tokenWith(['PATIENT']), expires_in: 900, username: 'paciente1' }])
    await refreshSession()
    expect(fetch.mock.calls[0][0]).toContain('/api/v1/auth/refresh')
    expect(fetch.mock.calls[0][1]).toMatchObject(asJson)
  })

  it('signs out with the cookie and a JSON body', async () => {
    const fetch = stubFetch([200, {}])
    await signOut()
    expect(fetch.mock.calls[0][0]).toContain('/api/v1/auth/logout')
    expect(fetch.mock.calls[0][1]).toMatchObject(asJson)
  })
})
