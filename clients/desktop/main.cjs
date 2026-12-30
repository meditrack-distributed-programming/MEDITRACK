// Desktop client of MediTrack: a window that shows the web client built in ../web.
// The page has no Node.js access and can only load its own bundled files.
const { app, BrowserWindow, ipcMain, Menu, net, protocol, safeStorage, shell } = require('electron')
const fs = require('node:fs/promises')
const path = require('node:path')
const { pathToFileURL } = require('node:url')
const { keycloakAddress, keycloakSignIn } = require('./keycloak.cjs')
// Inside the installer, package.json also carries the Keycloak address of its environment
const metadata = require('./package.json')

const ORIGIN = 'app://meditrack'
const ROOT = path.join(__dirname, 'renderer')
// Services the page may call (MS-01, MS-02, MS-03, MS-06); the web build decides which ones it uses
const API = process.env.MEDITRACK_CONNECT_SRC || 'http://localhost:8081 http://localhost:8082 http://localhost:8083 http://localhost:8086 https:'
const CSP = [
  "default-src 'self'",
  "script-src 'self'",
  "style-src 'self'",
  "img-src 'self' data:",
  `connect-src ${API}`,
  "object-src 'none'",
  "base-uri 'none'",
  "form-action 'none'",
  "frame-ancestors 'none'",
].join('; ')

// A secure origin of its own, so the services can allow it in CORS like any web origin
protocol.registerSchemesAsPrivileged([
  { scheme: 'app', privileges: { standard: true, secure: true, supportFetchAPI: true } },
])

async function serveBundledFile(request) {
  const url = new URL(request.url)
  const relative = decodeURIComponent(url.pathname === '/' ? '/index.html' : url.pathname)
  const file = path.normalize(path.join(ROOT, relative))
  // Nothing outside the bundled files can be read
  if (url.host !== 'meditrack' || !file.startsWith(ROOT + path.sep)) {
    return new Response('Not found', { status: 404 })
  }
  const response = await net.fetch(pathToFileURL(file).toString())
  const headers = new Headers(response.headers)
  headers.set('Content-Security-Policy', CSP)
  return new Response(response.body, { status: response.status, headers })
}

// The refresh token of Keycloak is kept encrypted with the key of the Windows user (DPAPI), so the
// file is useless on another computer or for another user. Only this process reads it.
const sessionFile = () => path.join(app.getPath('userData'), 'session.bin')

const encryptedStore = {
  async save(token) {
    // Without encryption nothing is saved: the session lasts until the app closes
    if (!(await safeStorage.isAsyncEncryptionAvailable())) return
    await fs.writeFile(sessionFile(), await safeStorage.encryptStringAsync(token))
  },
  async load() {
    try {
      // shouldReEncrypt is not needed: every renewal saves a new token, encrypted with the current key
      const { result } = await safeStorage.decryptStringAsync(await fs.readFile(sessionFile()))
      return result
    } catch {
      // No file, or one that this user cannot decrypt: there is no session to restore
      return null
    }
  },
  async clear() {
    await fs.rm(sessionFile(), { force: true })
  },
}

function onlyFromTheApp(event) {
  // Not URL.origin: for a scheme of our own it is "null"
  if (!event.senderFrame || !event.senderFrame.url.startsWith(`${ORIGIN}/`)) {
    throw new Error('Refused: the call does not come from the app')
  }
}

// Same limits as the sign-in of MS-01: a directory username (sAMAccountName, at most 20 characters)
// and a password of at most 128 characters
const isText = (value, max) => typeof value === 'string' && value.length > 0 && value.length <= max

// The page reaches Keycloak only through these three calls of preload.cjs
function handleSignIn() {
  const keycloak = keycloakSignIn({
    keycloakUrl: keycloakAddress(process.env, metadata),
    store: encryptedStore,
    // The network of Chromium, with the proxy and the certificates of Windows
    fetch: (address, options) => net.fetch(address, options),
  })

  // The password goes from the form to Keycloak once; it is never stored or written to the log
  ipcMain.handle('auth:sign-in', async (event, username, password) => {
    onlyFromTheApp(event)
    if (!isText(username, 20) || !isText(password, 128)) return null
    return keycloak.signIn(username, password)
  })

  ipcMain.handle('auth:renew', async (event) => {
    onlyFromTheApp(event)
    return keycloak.renew()
  })

  ipcMain.handle('auth:sign-out', async (event) => {
    onlyFromTheApp(event)
    await keycloak.signOut()
  })
}

function createWindow() {
  const window = new BrowserWindow({
    width: 1280,
    height: 800,
    minWidth: 960,
    minHeight: 640,
    title: 'MediTrack',
    icon: path.join(__dirname, 'assets', 'icon.png'),
    backgroundColor: '#F6F8F9',
    show: false,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      webSecurity: true,
    },
  })
  window.once('ready-to-show', () => window.show())

  // New windows and navigation away from the app are refused; web links open in the browser
  window.webContents.setWindowOpenHandler(({ url }) => {
    if (url.startsWith('https://')) void shell.openExternal(url)
    return { action: 'deny' }
  })
  window.webContents.on('will-navigate', (event, url) => {
    if (!url.startsWith(ORIGIN)) event.preventDefault()
  })

  if (process.env.MEDITRACK_SMOKE_TEST) {
    // Prints what the window shows and closes: used to check the build without a person
    window.webContents.once('did-finish-load', async () => {
      const text = await window.webContents.executeJavaScript(
        "document.title + ' | ' + document.querySelector('h1')?.textContent",
      )
      console.log(`Window loaded: ${text}`)
      console.log(`Isolation: contextIsolation=${window.webContents.getLastWebPreferences().contextIsolation}`)
      const bridge = await window.webContents.executeJavaScript(
        "Object.keys(window.meditrackDesktop ?? {}).join(',') + ' | node=' + typeof window.require",
      )
      console.log(`Sign-in bridge: ${bridge}`)
      app.quit()
    })
  }
  void window.loadURL(`${ORIGIN}/index.html`)
}

app.whenReady().then(() => {
  protocol.handle('app', serveBundledFile)
  handleSignIn()
  Menu.setApplicationMenu(null)
  createWindow()
  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow()
  })
})

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit()
})
