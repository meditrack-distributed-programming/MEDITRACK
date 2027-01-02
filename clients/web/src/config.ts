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

// The live deadline alerts (MQTT over WebSocket): behind the gateway on /mqtt of the same address,
// locally the Web MQTT port of RabbitMQ
export const liveAlertsUrl =
  import.meta.env.VITE_MQTT_URL ??
  (base === undefined ? 'ws://localhost:15675/ws' : `${(base || window.location.origin).replace(/^http/, 'ws')}/mqtt`)

// Keycloak signs the people in; the browser opens its page, so it is never behind the gateway
export const keycloakUrl = import.meta.env.VITE_KEYCLOAK_URL?.replace(/\/$/, '') ?? 'http://localhost:8180'
