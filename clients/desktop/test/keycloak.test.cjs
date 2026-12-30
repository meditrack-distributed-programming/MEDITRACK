// Tests of the sign-in of the desktop app, with the test runner of Node (node --test)
const assert = require('node:assert/strict')
const { test } = require('node:test')
const { keycloakAddress, keycloakSignIn } = require('../keycloak.cjs')

function memoryStore(saved = null) {
  return {
    get saved() { return saved },
    save: async (token) => { saved = token },
    load: async () => saved,
    clear: async () => { saved = null },
  }
}

test('signing in sends the password grant and gives the page only the access token', async () => {
  const store = memoryStore()
  let sent
  const fetch = async (address, options) => {
    sent = { address: String(address), fields: Object.fromEntries(new URLSearchParams(options.body)) }
    return Response.json({ access_token: 'access-token', expires_in: 900, refresh_token: 'refresh-token' })
  }
  const keycloak = keycloakSignIn({ keycloakUrl: 'http://localhost:8180', store, fetch })

  const tokens = await keycloak.signIn('physician01', 'password-of-the-test')

  assert.equal(sent.address, 'http://localhost:8180/realms/meditrack/protocol/openid-connect/token')
  assert.deepEqual(sent.fields, {
    client_id: 'meditrack-desktop', grant_type: 'password', scope: 'openid',
    username: 'physician01', password: 'password-of-the-test',
  })
  assert.deepEqual(tokens, { access_token: 'access-token', expires_in: 900 })
  assert.equal(store.saved, 'refresh-token')
})

test('signing out forgets the session here even when Keycloak cannot be reached', async () => {
  const store = memoryStore('refresh-token-of-the-test')
  const calls = []
  const fetch = async (address) => {
    calls.push(String(address))
    throw new TypeError('fetch failed')
  }
  const keycloak = keycloakSignIn({ keycloakUrl: 'http://localhost:8180', store, fetch })

  await keycloak.signOut()

  assert.equal(store.saved, null)
  assert.deepEqual(calls, ['http://localhost:8180/realms/meditrack/protocol/openid-connect/logout'])
})

test('the installer uses the Keycloak of its environment unless the variable says otherwise', () => {
  const qa = { keycloakUrl: 'https://qa.example.test' }

  assert.equal(keycloakAddress({}, qa), 'https://qa.example.test')
  assert.equal(keycloakAddress({ MEDITRACK_KEYCLOAK_URL: 'http://localhost:9999' }, qa), 'http://localhost:9999')
  assert.equal(keycloakAddress({}, {}), 'http://localhost:8180')
})
