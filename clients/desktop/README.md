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
`npm run package` do not build the web client by themselves.

## Icon

`assets/icon.png` (512 x 512, transparent) is the icon of the window, the taskbar and the Windows
program. It is drawn from `clients/web/public/favicon.svg`, which stays the single source of the
logo. If the logo changes, render the SVG again to a 512 x 512 PNG and replace this file.

## Security

- `contextIsolation` on, `nodeIntegration` off and `sandbox` on. The preload script `preload.cjs`
  exposes only three functions to the page (`window.meditrackSession`: save, load, clear).
- The session token of MS-01 is kept in `session.bin`, in the user data folder of the app, encrypted
  with Electron `safeStorage` (DPAPI on Windows: only the same Windows user can read it). It lets
  the app restore the session after it is closed, within the limits of MS-01 (30 minutes without
  use, 8 hours in total). Signing out deletes the file. The main process refuses calls that do not
  come from `app://meditrack`.
- The page is served from its own origin, `app://meditrack`, and only from the bundled files.
- A Content Security Policy limits scripts and styles to the app and network calls to the services
  (`MEDITRACK_CONNECT_SRC`, default `http://localhost:8081 http://localhost:8086 https:`).
- New windows and navigation away from the app are refused.

The services allow the origin `app://meditrack` in CORS. To point at other services, build the web
client with the variables described in `clients/web/README.md`.
