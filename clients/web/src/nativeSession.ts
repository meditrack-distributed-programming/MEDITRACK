/**
 * Where a desktop or mobile app keeps the session token: the secure storage of the device.
 * The browser has none (it uses the HttpOnly cookie of MS-01), so there this is null.
 */
export interface SecureSession {
  save(token: string): Promise<void>
  load(): Promise<string | null>
  clear(): Promise<void>
}

declare global {
  interface Window {
    /** Exposed by the preload script of the desktop app (Electron safeStorage) */
    meditrackSession?: SecureSession
  }
}

export function secureSession(): SecureSession | null {
  return window.meditrackSession ?? null
}
