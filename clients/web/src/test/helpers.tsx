import { render } from '@testing-library/react'
import type { ReactElement } from 'react'
import { vi } from 'vitest'
import { LanguageProvider, type Language } from '../i18n'

export function renderIn(ui: ReactElement, language: Language = 'en') {
  return render(<LanguageProvider initial={language}>{ui}</LanguageProvider>)
}

/** Answers each fetch call in order with the given status and JSON body. */
export function stubFetch(...answers: Array<[number, unknown]>) {
  const fetch = vi.fn()
  for (const [status, body] of answers) {
    fetch.mockResolvedValueOnce(
      new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } }),
    )
  }
  vi.stubGlobal('fetch', fetch)
  return fetch
}

/** A token whose payload holds the given roles; the signature is not checked by the client. */
export function tokenWith(roles: string[], name?: string) {
  const encode = (value: object) => {
    const bytes = new TextEncoder().encode(JSON.stringify(value))
    return btoa(String.fromCharCode(...bytes)).replace(/=+$/, '').replace(/\+/g, '-').replace(/\//g, '_')
  }
  return `${encode({ alg: 'RS256' })}.${encode({ sub: 'account-1', roles, name })}.signature`
}
