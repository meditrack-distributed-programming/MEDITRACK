/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_API_BASE_URL?: string
  readonly VITE_IDENTITY_URL?: string
  readonly VITE_NOTIFICATIONS_URL?: string
  readonly VITE_FACILITIES_URL?: string
  readonly VITE_REFERRALS_URL?: string
  readonly VITE_PATIENTS_URL?: string
  readonly VITE_AUDIT_URL?: string
  readonly VITE_TRACKING_URL?: string
  readonly VITE_MQTT_URL?: string
  readonly VITE_KEYCLOAK_URL?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
