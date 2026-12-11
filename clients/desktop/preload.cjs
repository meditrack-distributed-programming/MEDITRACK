// The only door between the page and the secure storage of the computer: three functions, nothing
// else. The page never sees Node.js, the file or the key; the main process does the work.
const { contextBridge, ipcRenderer } = require('electron')

contextBridge.exposeInMainWorld('meditrackSession', {
  save: (token) => ipcRenderer.invoke('session:save', token),
  load: () => ipcRenderer.invoke('session:load'),
  clear: () => ipcRenderer.invoke('session:clear'),
})
