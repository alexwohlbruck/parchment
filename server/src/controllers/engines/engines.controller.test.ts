import { afterAll, beforeEach, describe, expect, mock, test } from 'bun:test'
import { mkdir, mkdtemp, rm, symlink, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { createTestApp, req } from '../../test/app'
import { authMockModule, resetAuth, setAuthUser, setPermissions, TEST_USER } from '../../test/auth-mock'
import { PermissionId } from '../../types/auth.types'

let granted: PermissionId[] = []
mock.module('../../middleware/auth.middleware', () => authMockModule())
mock.module('../../services/auth/permissions.service', () => ({
  getPermissions: async (userId: string) => (userId === TEST_USER.id ? granted : []),
}))

const dir = await mkdtemp(join(tmpdir(), 'engine-'))
process.env.RESSEL_MODULE_DIR = join(dir, 'modules')
const { readPass, signPass } = await import('../../services/engines/ressel-module.service')
const app = createTestApp((await import('./engines.controller')).default)

const allow = (...permissions: PermissionId[]) => {
  granted = permissions
  setPermissions(permissions)
}

async function install(build: string) {
  await mkdir(join(dir, 'modules', build, 'fonts'), { recursive: true })
  await writeFile(join(dir, 'modules', build, 'ressel.mjs'), 'export {}')
  await writeFile(join(dir, 'modules', build, 'engine.wasm'), 'wasm')
  await writeFile(join(dir, 'modules', build, 'fonts', 'inter.ttf'), 'font')
  await writeFile(join(dir, 'modules', build, 'ressel.mjs.map'), 'source')
  await writeFile(join(dir, 'secret.js'), 'secret')
  await writeFile(join(dir, 'modules', 'current'), `${build}\n`)
}

const modulePath = async () => (await req(app).get('/engines/ressel')).body.path as string

beforeEach(async () => {
  resetAuth()
  allow(PermissionId.MAP_RESSEL_ENGINE)
  await rm(join(dir, 'modules'), { recursive: true, force: true })
})
afterAll(() => rm(dir, { recursive: true, force: true }))

describe('GET /engines/ressel', () => {
  test('is not found while the server has no module', async () => {
    expect((await req(app).get('/engines/ressel')).status).toBe(404)
  })

  test('lists what a device needs to keep the build', async () => {
    await install('a1b2')
    const { files } = (await req(app).get('/engines/ressel')).body
    expect(files).toEqual([
      { name: 'engine.wasm', bytes: 4 },
      { name: 'fonts/inter.ttf', bytes: 4 },
      { name: 'ressel.mjs', bytes: 9 },
    ])
  })

  test('serves the same published build without an account or engine permission', async () => {
    await install('a1b2')
    allow()
    expect(await modulePath()).toBe('/engines/ressel/public/a1b2/ressel.mjs')
    setAuthUser(null)
    expect((await req(app).get(await modulePath())).status).toBe(200)
  })

  test('does not publish old builds, source maps or linked files', async () => {
    await install('a1b2')
    const old = await modulePath()
    await install('c3d4')
    await symlink(join(dir, 'secret.js'), join(dir, 'modules', 'c3d4', 'link.js'))
    const entry = await modulePath()
    for (const path of [old, entry + '.map', entry.replace('ressel.mjs', 'link.js')]) {
      expect((await req(app).get(path)).status).toBe(404)
    }
  })

  test('takes up a new build without a restart', async () => {
    await install('a1b2')
    await install('c3d4')
    expect(await modulePath()).toContain('/c3d4/')
  })
})

describe('GET /engines/ressel/:pass/:build/*', () => {
  test('serves the module and the files beside it', async () => {
    await install('a1b2')
    const entry = await modulePath()
    const expected = {
      'ressel.mjs': 'text/javascript',
      'engine.wasm': 'application/wasm',
      'fonts/inter.ttf': 'font/ttf',
    }
    for (const [file, type] of Object.entries(expected)) {
      const res = await req(app).get(entry.replace('ressel.mjs', file))
      expect(res.status).toBe(200)
      expect(res.headers.get('content-type')).toBe(type)
      expect(res.headers.get('cache-control')).toBe('public, max-age=604800, immutable')
    }
  })

  test('stops serving once the permission is taken away', async () => {
    await install('a1b2')
    const entry = (await modulePath()).replace('public', signPass(TEST_USER.id))
    expect((await req(app).get(entry)).status).toBe(200)
    allow()
    expect((await req(app).get(entry)).status).toBe(403)
  })

  test('refuses a forged pass and serves nothing else', async () => {
    await install('a1b2')
    const entry = (await modulePath()).replace('public', signPass(TEST_USER.id))
    const pass = entry.split('/')[3]
    const [, expires, signature] = pass.split('.')
    const other = Buffer.from('someone-else').toString('base64url')
    for (const forged of ['x', `${other}.${expires}.${signature}`, `${pass}x`]) {
      expect((await req(app).get(entry.replace(pass, forged))).status).toBe(403)
    }
    const root = `/engines/ressel/${pass}`
    for (const path of ['a1b2/none.js', 'a1b2/ressel.mjs.map', 'a1b2/..%2F..%2Fsecret.js', '..%2F../secret.js', '%2E%2E/secret.js']) {
      expect((await req(app).get(`${root}/${path}`)).status).toBeGreaterThanOrEqual(400)
    }
  })
})

describe('passes', () => {
  const day = 24 * 60 * 60 * 1000

  test('stay the same within a week and run out after two', () => {
    const pass = signPass('u.1', 0)
    expect(signPass('u.1', 6 * day)).toBe(pass)
    expect(readPass(pass, 13 * day)).toBe('u.1')
    expect(readPass(pass, 14 * day)).toBeNull()
  })
})
