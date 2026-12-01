// Desktop client of MediTrack: a window that shows the web client built in ../web.
// The page has no Node.js access and can only load its own bundled files.
const { app, BrowserWindow, Menu, net, protocol, shell } = require('electron')
const path = require('node:path')
const { pathToFileURL } = require('node:url')

const ORIGIN = 'app://meditrack'
const ROOT = path.join(__dirname, 'renderer')
// Services the page may call; the web build decides which ones it uses
const API = process.env.MEDITRACK_CONNECT_SRC || 'http://localhost:8081 http://localhost:8086 https:'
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

function createWindow() {
  const window = new BrowserWindow({
    width: 1280,
    height: 800,
    minWidth: 960,
    minHeight: 640,
    title: 'MediTrack',
    backgroundColor: '#F6F8F9',
    show: false,
    webPreferences: {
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
      app.quit()
    })
  }
  void window.loadURL(`${ORIGIN}/index.html`)
}

app.whenReady().then(() => {
  protocol.handle('app', serveBundledFile)
  Menu.setApplicationMenu(null)
  createWindow()
  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow()
  })
})

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit()
})
