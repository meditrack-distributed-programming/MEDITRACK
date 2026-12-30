# Desktop client

Electron 45 window that shows the build of the web client (`clients/web`).

Run the commands from the root of the repository. Turborepo builds `meditrack-web` first, because
this client depends on it, and `build` copies `clients/web/dist` to `renderer/`.

| Command | What it does |
| --- | --- |
| `npm ci` | Installs Electron and electron-builder (one lockfile in the root) |
| `npm run desktop` | Builds the web client, copies it to `renderer/` and opens the window |
| `npm run desktop:package` | Writes the Windows program to `clients/desktop/release/win-unpacked/MediTrack.exe` |

Inside `clients/desktop`, `npm run build` only copies an existing web build, and `npm start` and
`npm run package` do not build the web client by themselves. `npm run test:unit` runs the tests of
the sign-in (`test/`, with the test runner of Node).

## Sign-in with Keycloak

The person signs in on the form of the app, without a browser or a second window (`main.cjs` and
`keycloak.cjs`):

1. The form sends the username and the password to the main process through `window.meditrackDesktop`.
2. The main process checks their length and sends them once to Keycloak with the password grant
   (`grant_type=password`) of the public client `meditrack-desktop`. It never stores nor logs them.
3. Keycloak checks the password against the directory. Wrong credentials, a disabled account or an
   account locked after 5 failed tries all give the same message: "Invalid credentials".
4. The page gets only the access token (15 minutes); the refresh token stays in the main process.

Why the password grant here (owner decision of 2026-12-27): the app and Keycloak belong to the same
system, and the person should not leave the app to sign in. OAuth 2.1 removes this grant because
the app sees the password; that is acceptable only for a first-party app like this one. The grant is
enabled only for `meditrack-desktop`, which has no other flow; the web and Android clients keep the
Keycloak page with PKCE.

When the app opens again, the saved refresh token gives a new access token, so the session goes on
while Keycloak keeps it open. "Sign out" deletes the saved token first and then closes the Keycloak
session.

| Variable | Default | Use |
| --- | --- | --- |
| `MEDITRACK_KEYCLOAK_URL` | `keycloakUrl` of `package.json`, else `http://localhost:8180` | Keycloak, as this computer reaches it |

The installer of QA and production needs no variable: the deploy job writes the Keycloak address of
its environment into the `package.json` of the installer (`-c.extraMetadata.keycloakUrl=...`), and
`keycloakAddress` in `keycloak.cjs` uses it when the variable is not set. The variable still wins, for
development against another Keycloak.

## Icon

`assets/icon.png` (512 x 512, transparent) is the icon of the window, the taskbar and the Windows
program. It is drawn from `clients/web/public/favicon.svg`, which stays the single source of the
logo. If the logo changes, render the SVG again to a 512 x 512 PNG and replace this file.

## Security

- `contextIsolation` on, `nodeIntegration` off and `sandbox` on. The preload script `preload.cjs`
  exposes only three functions to the page (`window.meditrackDesktop`: signIn, renew, signOut).
- The password goes from the form to Keycloak once, through the main process; it is kept in no file
  and in no log.
- The refresh token of Keycloak is kept in `session.bin`, in the user data folder of the app,
  encrypted with Electron `safeStorage` (DPAPI on Windows: only the same Windows user can read it).
  Only the main process reads it; the page never sees it. Signing out deletes the file. The main
  process refuses calls that do not come from `app://meditrack`.
- The page is served from its own origin, `app://meditrack`, and only from the bundled files.
- A Content Security Policy limits scripts and styles to the app and network calls to the services
  (`MEDITRACK_CONNECT_SRC`, default `http://localhost:8081 http://localhost:8082 http://localhost:8083
  http://localhost:8086 https:`).
- New windows and navigation away from the app are refused.

The services allow the origin `app://meditrack` in CORS. To point at other services, build the web
client with the variables described in `clients/web/README.md`.
