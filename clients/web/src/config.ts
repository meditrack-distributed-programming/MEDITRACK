// Addresses of the services, fixed when the app is built. VITE_API_BASE_URL serves all through one
// gateway (QA, production); without it each service is reached on its own local port.
const base = import.meta.env.VITE_API_BASE_URL?.replace(/\/$/, '')

export const identityUrl =
  base ?? import.meta.env.VITE_IDENTITY_URL?.replace(/\/$/, '') ?? 'http://localhost:8081'

export const notificationsUrl =
  base ?? import.meta.env.VITE_NOTIFICATIONS_URL?.replace(/\/$/, '') ?? 'http://localhost:8086'

export const facilitiesUrl =
  base ?? import.meta.env.VITE_FACILITIES_URL?.replace(/\/$/, '') ?? 'http://localhost:8082'

export const referralsUrl =
  base ?? import.meta.env.VITE_REFERRALS_URL?.replace(/\/$/, '') ?? 'http://localhost:8083'

export const patientsUrl =
  base ?? import.meta.env.VITE_PATIENTS_URL?.replace(/\/$/, '') ?? 'http://localhost:8091'

export const auditUrl =
  base ?? import.meta.env.VITE_AUDIT_URL?.replace(/\/$/, '') ?? 'http://localhost:8089'

export const trackingUrl =
  base ?? import.meta.env.VITE_TRACKING_URL?.replace(/\/$/, '') ?? 'http://localhost:8085'

/**
 * Address of the live deadline alerts (MQTT over WebSocket). VITE_MQTT_URL wins; locally it is the
 * Web MQTT port of RabbitMQ, and behind the nginx of the web image (an empty base) /mqtt of the same
 * address. API Gateway (QA, production) carries no WebSocket: there it is null and the screen shows
 * the list only.
 */
export function liveAlertsAddress(base: string | undefined, mqttUrl: string | undefined, origin: string): string | null {
  if (mqttUrl) return mqttUrl
  if (base === undefined) return 'ws://localhost:15675/ws'
  if (base === '') return `${origin.replace(/^http/, 'ws')}/mqtt`
  return null
}

export const liveAlertsUrl = liveAlertsAddress(base, import.meta.env.VITE_MQTT_URL, window.location.origin)

// Keycloak signs the people in; the browser opens its page, so it is never behind the gateway
export const keycloakUrl = import.meta.env.VITE_KEYCLOAK_URL?.replace(/\/$/, '') ?? 'http://localhost:8180'
