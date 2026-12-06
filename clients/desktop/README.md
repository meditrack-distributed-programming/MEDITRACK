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

## Security

- `contextIsolation` on, `nodeIntegration` off and `sandbox` on; there is no preload script.
- The page is served from its own origin, `app://meditrack`, and only from the bundled files.
- A Content Security Policy limits scripts and styles to the app and network calls to the services
  (`MEDITRACK_CONNECT_SRC`, default `http://localhost:8081 http://localhost:8086 https:`).
- New windows and navigation away from the app are refused.

The services allow the origin `app://meditrack` in CORS. To point at other services, build the web
client with the variables described in `clients/web/README.md`.
