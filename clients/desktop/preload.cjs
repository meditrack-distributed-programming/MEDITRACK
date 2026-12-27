// The only door between the page and Keycloak: three functions, nothing else. The page never sees
// Node.js, the refresh token or the key that encrypts it; the main process does the work.
const { contextBridge, ipcRenderer } = require('electron')

contextBridge.exposeInMainWorld('meditrackDesktop', {
  signIn: (username, password) => ipcRenderer.invoke('auth:sign-in', username, password),
  renew: () => ipcRenderer.invoke('auth:renew'),
  signOut: () => ipcRenderer.invoke('auth:sign-out'),
})
