import { keycloakUrl } from './config'

// Sign-in of the browser with Keycloak: authorization code with PKCE (RFC 7636, RFC 9700).
// This file only builds the addresses and checks the answer; api.ts makes the calls.

/** Endpoints of the meditrack realm */
export const realmUrl = `${keycloakUrl}/realms/meditrack/protocol/openid-connect`

export const CLIENT_ID = 'meditrack-web'

// Kept in the tab only while the person is on the Keycloak page; removed as soon as they return
const PENDING_KEY = 'meditrack.oidc.pending'

/** Where Keycloak sends the person back: the root of the web client */
export const redirectUri = () => `${window.location.origin}/`

function base64Url(bytes: Uint8Array) {
  return btoa(String.fromCharCode(...bytes)).replace(/=+$/, '').replace(/\+/g, '-').replace(/\//g, '_')
}

/** 32 random bytes as text: used for the verifier and for the state */
function randomText() {
  return base64Url(crypto.getRandomValues(new Uint8Array(32)))
}

/** The challenge sent to Keycloak: SHA-256 of the verifier, in base64url (method S256) */
export async function challengeOf(verifier: string) {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier))
  return base64Url(new Uint8Array(digest))
}

/**
 * The address of the Keycloak sign-in page. The verifier stays in this tab and only its hash
 * travels, so a stolen code is useless. With silent, Keycloak answers at once: with a code when its
 * own session is still open, or with the error login_required. The language (en, es) is passed so
 * the Keycloak page speaks the language chosen in the web client.
 */
export async function signInUrl(silent = false, language?: string) {
  const verifier = randomText()
  const state = randomText()
  sessionStorage.setItem(PENDING_KEY, JSON.stringify({ verifier, state }))
  const query = new URLSearchParams({
    client_id: CLIENT_ID,
    response_type: 'code',
    scope: 'openid',
    redirect_uri: redirectUri(),
    state,
    code_challenge: await challengeOf(verifier),
    code_challenge_method: 'S256',
  })
  if (silent) query.set('prompt', 'none')
  if (language) query.set('ui_locales', language)
  return `${realmUrl}/auth?${query}`
}

/** What Keycloak sent back in the address */
export type Answer =
  | { kind: 'none' }
  | { kind: 'code'; code: string; verifier: string }
  | { kind: 'refused'; error: string }

/**
 * Reads the answer of Keycloak from the address. The state must be the one this tab sent:
 * otherwise the answer belongs to someone else (CSRF) and is ignored.
 */
export function readAnswer(address: URL): Answer {
  const code = address.searchParams.get('code')
  const error = address.searchParams.get('error')
  if (!code && !error) return { kind: 'none' }

  const saved = sessionStorage.getItem(PENDING_KEY)
  sessionStorage.removeItem(PENDING_KEY)
  const pending = saved ? (JSON.parse(saved) as { verifier: string; state: string }) : null
  if (!pending || pending.state !== address.searchParams.get('state')) {
    return { kind: 'refused', error: 'invalid_state' }
  }
  if (error || !code) return { kind: 'refused', error: error ?? 'no_code' }
  return { kind: 'code', code, verifier: pending.verifier }
}

/** The address that closes the Keycloak session and brings the person back to the web client */
export function signOutUrl(idToken: string | null) {
  const query = new URLSearchParams({ client_id: CLIENT_ID, post_logout_redirect_uri: redirectUri() })
  if (idToken) query.set('id_token_hint', idToken)
  return `${realmUrl}/logout?${query}`
}
