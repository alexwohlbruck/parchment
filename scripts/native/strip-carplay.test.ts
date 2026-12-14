import { afterEach, expect, test } from 'bun:test'
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const script = join(import.meta.dir, '../../ios/scripts/strip-carplay.sh')
const scene = (role: string, name: string) =>
  `<key>${role}</key><array><dict><key>UISceneConfigurationName</key><string>${name}</string></dict></array>`
const manifest = `<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0"><dict>
<key>CFBundleName</key><string>Parchment</string>
<key>UIApplicationSceneManifest</key><dict>
<key>UIApplicationSupportsMultipleScenes</key><true/>
<key>CPSupportsInstrumentClusterNavigationScene</key><true/>
<key>CPSupportsDashboardNavigationScene</key><true/>
<key>UISceneConfigurations</key><dict>
${scene('CPTemplateApplicationSceneSessionRoleApplication', 'CarPlay')}
${scene('CPTemplateApplicationInstrumentClusterSceneSessionRoleApplication', 'CarPlayCluster')}
${scene('CPTemplateApplicationDashboardSceneSessionRoleApplication', 'CarPlayDashboard')}
</dict></dict></dict></plist>`

let dir: string
afterEach(() => rmSync(dir, { recursive: true, force: true }))

function strip(carplay: string) {
  dir = mkdtempSync(join(tmpdir(), 'strip-carplay-'))
  writeFileSync(join(dir, 'Info.plist'), manifest)
  const env = { ...process.env, TARGET_BUILD_DIR: dir, INFOPLIST_PATH: 'Info.plist', PARCHMENT_CARPLAY: carplay }
  expect(Bun.spawnSync(['bash', script], { env }).exitCode).toBe(0)
  const json = Bun.spawnSync(['plutil', '-convert', 'json', '-o', '-', join(dir, 'Info.plist')]).stdout.toString()
  return JSON.parse(json)
}

test.skipIf(process.platform !== 'darwin')('a build without CarPlay keeps only the app window', () => {
  expect(strip('NO')).toEqual({ CFBundleName: 'Parchment', UIApplicationSceneManifest: { UIApplicationSupportsMultipleScenes: true } })
})

test.skipIf(process.platform !== 'darwin')('a CarPlay build keeps every scene', () => {
  const scenes = strip('YES').UIApplicationSceneManifest
  expect(scenes.CPSupportsDashboardNavigationScene).toBe(true)
  expect(Object.keys(scenes.UISceneConfigurations)).toHaveLength(3)
})
