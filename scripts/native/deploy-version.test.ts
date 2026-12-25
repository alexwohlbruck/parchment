import { afterEach, expect, test } from 'bun:test'
import { cpSync, mkdtempSync, readFileSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const root = join(import.meta.dir, '../..')
const files = ['ios/project.yml', 'android/app/build.gradle.kts', 'android/wear/build.gradle.kts']
let dir: string

afterEach(() => rmSync(dir, { recursive: true, force: true }))

function stamp(version: string) {
  dir = mkdtempSync(join(tmpdir(), 'deploy-version-'))
  for (const file of files) cpSync(join(root, file), join(dir, file), { recursive: true })
  const run = Bun.spawnSync(
    ['bash', '-c', `source "${root}/deploy.sh" && update_ios_project_version "$1" && update_android_gradle_version "$1"`, '_', version],
    { cwd: dir },
  )
  expect(run.exitCode).toBe(0)
  const read = (file: string) => readFileSync(join(dir, file), 'utf8')
  const field = (file: string, pattern: RegExp) => read(file).match(pattern)?.[1]
  return {
    ios: [field(files[0], /MARKETING_VERSION: "(.*)"/), field(files[0], /CURRENT_PROJECT_VERSION: "(\d+)"/)],
    phone: [field(files[1], /versionName = "(.*)"/), field(files[1], /versionCode = (\d+)/)],
    wear: [field(files[2], /versionName = "(.*)"/), field(files[2], /versionCode = (\d+)/)],
  }
}

test('every native app is stamped from one version', () => {
  expect(stamp('5.4.3-2')).toEqual({
    ios: ['5.4.3', '10504032'],
    phone: ['5.4.3-2', '10504032'],
    wear: ['5.4.3-2', '20504032'],
  })
})

test('a version below the stamped build still moves both build numbers up', () => {
  const current = Number(readFileSync(join(root, files[1]), 'utf8').match(/versionCode = (\d+)/)?.[1])
  const { phone, wear } = stamp('0.0.1')
  expect(phone[1]).toBe(String(current + 1))
  expect(wear[1]).toBe(String(current + 1 + 10_000_000))
})
