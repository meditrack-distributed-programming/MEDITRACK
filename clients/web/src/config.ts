// Addresses of the services, fixed when the app is built. VITE_API_BASE_URL serves both through one
// gateway (QA, production); without it each service is reached on its own local port.
const base = import.meta.env.VITE_API_BASE_URL?.replace(/\/$/, '')

export const identityUrl =
  base ?? import.meta.env.VITE_IDENTITY_URL?.replace(/\/$/, '') ?? 'http://localhost:8081'

export const notificationsUrl =
  base ?? import.meta.env.VITE_NOTIFICATIONS_URL?.replace(/\/$/, '') ?? 'http://localhost:8086'
