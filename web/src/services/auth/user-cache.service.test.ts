import { describe, test, expect, beforeEach } from 'vitest'
import { readFileSync, readdirSync } from 'node:fs'
import { join, relative } from 'node:path'
import { setActivePinia, createPinia } from 'pinia'
import { ACCOUNT_SCOPES, clearAllUserCaches } from '@/services/auth/user-cache.service'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { useCollectionsStore } from '@/stores/library/collections.store'
import type { Bookmark } from '@/types/library.types'

/** Persisted keys that belong to the device, not the account, and survive sign-out. */
const DEVICE_STORAGE_KEYS = new Set([
  'unit-system',
  'floor-numbering',
  'shake-for-feedback',
  'home-sheet-start',
  'parchment-stashed-path',
  'parchment-command-uses',
  'free-roam-mode',
  'layer-appearances',
  'parchment-default-templates',
  'parchment-layer-visibility',
  'parchment-group-visibility',
  'map',
  'map-parked-settings',
  'map-hd-roads-default',
  'map-indoor-default',
  'map-controls',
  'map-compass-chosen',
  'map-camera',
  'parchment-offline-regions',
  'power-saver',
  'power-saver-auto',
  'ask-preferences',
  'device-only-settings',
  'excluded-modes',
  'trip-sort-preference',
  'routingPreferences',
  'speech-preferences',
  'guidance-preferences',
  'config',
  'vueuse-color-scheme',
])

const accountKeys = ACCOUNT_SCOPES.flatMap(scope => scope.storageKeys ?? [])

function storeSources(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
    const path = join(dir, entry.name)
    if (entry.isDirectory()) return storeSources(path)
    return entry.name.endsWith('.ts') && !entry.name.endsWith('.test.ts') ? [path] : []
  })
}

describe('clearAllUserCaches', () => {
  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
  })

  test('removes every account key and keeps the device ones', async () => {
    for (const key of accountKeys) localStorage.setItem(key, '"previous user"')
    localStorage.setItem('parchment-device-id', 'device-1')
    localStorage.setItem('parchment-selected-server', 'https://example.test')
    localStorage.setItem('config', '{}')

    await clearAllUserCaches()

    for (const key of accountKeys) expect(localStorage.getItem(key), key).toBeNull()
    expect(localStorage.getItem('parchment-device-id')).toBe('device-1')
    expect(localStorage.getItem('parchment-selected-server')).toBe('https://example.test')
    expect(localStorage.getItem('config')).toBe('{}')
  })

  test('resets live stores so their data is not written back', async () => {
    const bookmarks = useBookmarksStore()
    const collections = useCollectionsStore()
    bookmarks.setBookmarks([{ id: 'b1', name: 'Home' } as Bookmark])
    collections.setLastSavedCollectionId('c1')

    await clearAllUserCaches()

    expect(bookmarks.bookmarks).toEqual([])
    expect(collections.lastSavedCollectionId).toBeNull()
    expect(localStorage.getItem('bookmarks')).toBeNull()
    expect(localStorage.getItem('last-saved-collection-id')).toBeNull()
  })

  test('every key a store persists is either account or device state', () => {
    const storesDir = join(__dirname, '../../stores')
    const unclassified = storeSources(storesDir).flatMap(file => {
      const source = readFileSync(file, 'utf8')
      const keys = [...source.matchAll(/useStorage(?:<[\s\S]*?>)?\(\s*['"`]([^'"`]+)/g)].map(m => m[1])
      return keys
        .filter(key => !accountKeys.includes(key) && !DEVICE_STORAGE_KEYS.has(key))
        .map(key => `${relative(storesDir, file)}: ${key}`)
    })
    expect(unclassified).toEqual([])
  })
})
