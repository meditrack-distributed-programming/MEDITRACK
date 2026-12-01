// Copies the build of the web client into this project, where Electron and the installer find it
const fs = require('node:fs')
const path = require('node:path')

const source = path.join(__dirname, '..', '..', 'web', 'dist')
const target = path.join(__dirname, '..', 'renderer')
if (!fs.existsSync(path.join(source, 'index.html'))) {
  console.error('The web client is not built: run "npm run build" in clients/web first')
  process.exit(1)
}
fs.rmSync(target, { recursive: true, force: true })
fs.cpSync(source, target, { recursive: true })
console.log(`Copied the web client into ${path.relative(process.cwd(), target) || 'renderer'}`)
