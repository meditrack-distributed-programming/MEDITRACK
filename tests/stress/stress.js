// Stress test (k6): raises the users step by step up to a spike and checks that the public routes
// keep answering. It only uses routes without a session, so it also runs against QA or production.
//
// API_URL: address of the API. WEB_URL: address of the web client. KEYCLOAK_URL: address of Keycloak.
import http from 'k6/http'
import { check, sleep } from 'k6'

const API = __ENV.API_URL
const WEB = __ENV.WEB_URL
const KEYCLOAK = __ENV.KEYCLOAK_URL

export const options = {
  stages: [
    { duration: '20s', target: 10 },
    { duration: '30s', target: 30 },
    { duration: '10s', target: 60 }, // spike
    { duration: '30s', target: 60 },
    { duration: '20s', target: 0 }, // recovery
  ],
  thresholds: {
    http_req_failed: ['rate<0.05'],
    http_req_duration: ['p(95)<1500'],
    checks: ['rate>0.95'],
  },
}

export default function () {
  check(http.get(`${WEB}/`), { 'web client answers 200': (r) => r.status === 200 })

  check(http.get(`${KEYCLOAK}/realms/meditrack/protocol/openid-connect/certs`), {
    'Keycloak publishes the keys of the realm': (r) => r.status === 200,
  })

  // Without a session the inbox must refuse; that answer is the expected one, not a failure
  const inbox = http.get(`${API}/api/v1/notifications`, {
    responseCallback: http.expectedStatuses(401),
  })
  check(inbox, { 'MS-06 refuses an anonymous inbox': (r) => r.status === 401 })

  sleep(1)
}
