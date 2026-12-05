// Runs the Gradle wrapper of the repository from any workspace, on Windows and on Linux.
// Usage: node ../../scripts/gradle.cjs <gradle arguments>
const { spawnSync } = require('node:child_process')
const path = require('node:path')

const root = path.resolve(__dirname, '..')
const windows = process.platform === 'win32'
const wrapper = windows ? 'gradlew.bat' : './gradlew'

const result = spawnSync(wrapper, process.argv.slice(2), {
  cwd: root,
  stdio: 'inherit',
  shell: windows,
})

if (result.error) {
  console.error(result.error.message)
  process.exit(1)
}
process.exit(result.status ?? 1)
