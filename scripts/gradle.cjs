// Runs the Gradle wrapper of the repository from any workspace, on Windows and on Linux.
// In CI (Linux) it goes through .github/scripts/gradle-retry.sh, which repeats the run only when
// a dependency download fails (Maven Central answers 429 to the shared GitHub Actions addresses).
// Usage: node ../../scripts/gradle.cjs <gradle arguments>
const { spawnSync } = require('node:child_process')
const path = require('node:path')

const root = path.resolve(__dirname, '..')
const windows = process.platform === 'win32'
const args = process.argv.slice(2)

let command = windows ? 'gradlew.bat' : './gradlew'
let commandArgs = args
if (process.env.CI && !windows) {
  command = 'bash'
  commandArgs = ['.github/scripts/gradle-retry.sh', ...args]
}

const result = spawnSync(command, commandArgs, {
  cwd: root,
  stdio: 'inherit',
  shell: windows,
})

if (result.error) {
  console.error(result.error.message)
  process.exit(1)
}
process.exit(result.status ?? 1)
