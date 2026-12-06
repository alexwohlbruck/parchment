import 'fake-indexeddb/auto'
import { describe, test, expect, beforeEach } from 'vitest'
import {
  deleteVaultKeys,
  readSealed,
  removeSealed,
  writeSealed,
} from '@/services/storage/local-vault.service'

beforeEach(async () => {
  localStorage.clear()
  await deleteVaultKeys()
})

describe('local vault', () => {
  test('round-trips a value without leaving plaintext behind', async () => {
    await writeSealed('u1', 'routes', [{ name: 'Secret garden' }])

    expect(localStorage.getItem('routes')).toMatch(/^sealed:v1:/)
    expect(localStorage.getItem('routes')).not.toContain('Secret garden')
    expect(await readSealed('u1', 'routes')).toEqual([{ name: 'Secret garden' }])
  })

  test('seals a plaintext value in place', async () => {
    localStorage.setItem('routes', JSON.stringify([{ name: 'Secret garden' }]))

    expect(await readSealed('u1', 'routes')).toEqual([{ name: 'Secret garden' }])
    expect(localStorage.getItem('routes')).toMatch(/^sealed:v1:/)
    expect(await readSealed('u1', 'routes')).toEqual([{ name: 'Secret garden' }])
  })

  test('drops a plaintext value the caller rejects', async () => {
    localStorage.setItem('recents', JSON.stringify({ userId: 'u2', entries: [] }))

    expect(await readSealed('u1', 'recents', () => null)).toBeNull()
    expect(localStorage.getItem('recents')).toBeNull()
  })

  test('a value moved to another key or account does not open', async () => {
    await writeSealed('u1', 'routes', ['a'])
    const sealed = localStorage.getItem('routes')!

    localStorage.setItem('canvases', sealed)
    expect(await readSealed('u1', 'canvases')).toBeNull()
    expect(localStorage.getItem('canvases')).toBeNull()

    expect(await readSealed('u2', 'routes')).toBeNull()
  })

  test('nothing opens once the keys are deleted', async () => {
    await writeSealed('u1', 'routes', ['a'])
    await deleteVaultKeys()

    expect(await readSealed('u1', 'routes')).toBeNull()
  })

  test('a removal wins over a write still sealing', async () => {
    const pending = writeSealed('u1', 'routes', ['a'])
    removeSealed('routes')
    await pending

    expect(localStorage.getItem('routes')).toBeNull()
  })
})
