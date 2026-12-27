/**
 * Where the mobile app keeps the refresh token of Keycloak: the Android Keystore. The browser keeps
 * it in memory and the desktop app in its main process, so there this is null.
 */
export interface SecureSession {
  save(token: string): Promise<void>
  load(): Promise<string | null>
  clear(): Promise<void>
}

/** What the main process of the desktop app answers: never the refresh token, which stays there. */
export interface DesktopTokens {
  access_token: string
  expires_in: number
}

/**
 * The sign-in of the desktop app, done by its main process (clients/desktop/keycloak.cjs). Null
 * means that Keycloak refused or that there is no session to restore.
 */
export interface DesktopSignIn {
  signIn(username: string, password: string): Promise<DesktopTokens | null>
  renew(): Promise<DesktopTokens | null>
  signOut(): Promise<void>
}

declare global {
  interface Window {
    /** Exposed by the preload script of the desktop app */
    meditrackDesktop?: DesktopSignIn
    /** Injected by Capacitor inside the mobile app; isNativePlatform() is false in a browser */
    Capacitor?: { isNativePlatform?: () => boolean }
  }
}

const TOKEN_KEY = 'meditrack.refresh_token'

type Storage = typeof import('@aparajita/capacitor-secure-storage').SecureStorage

/**
 * Runs an operation with the plugin, which is loaded only inside the mobile app.
 * The plugin object is never returned from an async function: Capacitor would take the check for
 * `then` as a call to the plugin and fail with "SecureStorage.then() is not implemented".
 */
async function withStorage<T>(operation: (storage: Storage) => Promise<T>): Promise<T> {
  const { SecureStorage } = await import('@aparajita/capacitor-secure-storage')
  return operation(SecureStorage)
}

/** Android Keystore through the plugin */
function keystoreSession(): SecureSession {
  return {
    async save(token) {
      await withStorage((storage) => storage.set(TOKEN_KEY, token))
    },
    async load() {
      try {
        const token = await withStorage((storage) => storage.get(TOKEN_KEY))
        return typeof token === 'string' ? token : null
      } catch {
        return null
      }
    },
    async clear() {
      try {
        await withStorage((storage) => storage.remove(TOKEN_KEY))
      } catch {
        // Nothing stored, nothing to clear
      }
    },
  }
}

export function secureSession(): SecureSession | null {
  return window.Capacitor?.isNativePlatform?.() ? keystoreSession() : null
}
