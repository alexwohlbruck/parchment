import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia, type Pinia } from 'pinia'
import type { AppPreferences } from '@server/types/app-preferences.types'
import { useAppPreferencesStore } from './app-preferences.store'
import { useAppStore } from '@/stores/app.store'
import { useIdentityStore } from '@/stores/identity/identity.store'
import { useMapStore } from '@/stores/map/map.store'
import { useThemeStore } from '@/stores/theme.store'
import { useDeviceOnlyStore } from './device-only.store'
import { ControlVisibility, FloorNumbering, MapProjection } from '@/types/map.types'

const save = vi.hoisted(() => vi.fn(async (_patch: AppPreferences) => {}))
vi.mock('@/services/preferences.service', () => ({ saveAppPreferences: save }))

const layerAppearances = vi.hoisted(() => ({ adopt: vi.fn(async () => {}) }))
vi.mock('@/stores/layers/layer-appearance.store', () => ({
  useLayerAppearanceStore: () => ({ chosen: {}, adopt: layerAppearances.adopt }),
}))

const saved: AppPreferences = { theme: {}, map: {}, general: {}, layerAppearances: {}, security: {} }

let pinia: Pinia

beforeEach(() => {
  localStorage.clear()
  pinia = createPinia()
  setActivePinia(pinia)
  save.mockClear()
  layerAppearances.adopt.mockClear()
  vi.useFakeTimers()
})
afterEach(() => {
  ;(pinia as any)._s.forEach((store: { $dispose(): void }) => store.$dispose())
  vi.useRealTimers()
})

async function settle() {
  await vi.runAllTimersAsync()
}

describe('app preferences store', () => {
  it('takes the account values without echoing them back', async () => {
    useAppPreferencesStore().adopt({
      theme: { accentColor: 'teal', radius: 1, colorScheme: 'dark', uiTheme: 'parchment' },
      map: { basemap: 'satellite', roadLabels: false },
      general: { floorNumbering: FloorNumbering.ONE_BASED, homeSheetStart: 'library' },
      layerAppearances: { 'default:group:cycling': 'suitability' },
      security: { recoveryWordsSavedFor: 'key-1' },
    })
    await settle()

    const theme = useThemeStore()
    expect([theme.accentColor, theme.radius, theme.colorScheme, theme.uiTheme]).toEqual(['teal', 1, 'dark', 'parchment'])
    expect(document.documentElement.classList).toContain('ui-parchment')
    expect(useMapStore().settings).toMatchObject({ basemap: 'satellite', roadLabels: false })
    expect(useAppStore().floorNumbering).toBe(FloorNumbering.ONE_BASED)
    expect(useAppStore().homeSheetStart).toBe('library')
    expect(layerAppearances.adopt).toHaveBeenCalledWith({ 'default:group:cycling': 'suitability' }, undefined)
    expect(save).not.toHaveBeenCalled()
  })

  it('keeps its own value where the account holds one it cannot use', async () => {
    useAppPreferencesStore().adopt({
      ...saved,
      theme: { accentColor: 'chartreuse', radius: 0.25 },
      map: { basemap: 'lunar', projection: MapProjection.ALBERS, placeLabels: false },
    })
    await settle()

    expect(useThemeStore().accentColor).toBe('parchment')
    expect(useThemeStore().radius).toBe(0.25)
    expect(useMapStore().settings).toMatchObject({
      basemap: 'standard',
      projection: MapProjection.GLOBE,
      placeLabels: false,
    })
  })

  it('carries which recovery words were saved, and sends nothing before the account loads', async () => {
    const identity = useIdentityStore()
    const store = useAppPreferencesStore()
    expect(identity.recoveryWordsSavedFor).toBeUndefined()

    store.adopt({ ...saved, security: { recoveryWordsSavedFor: 'key-1' } })
    await settle()
    expect(identity.recoveryWordsSavedFor).toBe('key-1')
    expect(save).not.toHaveBeenCalled()

    identity.recoveryWordsSavedFor = 'key-2'
    await settle()
    expect(save).toHaveBeenCalledExactlyOnceWith({ security: { recoveryWordsSavedFor: 'key-2' } })

    identity.recoveryWordsSavedFor = undefined
    await settle()
    expect(save).toHaveBeenCalledOnce()
  })

  it('syncs when the recovery words reminder may next show, alongside the saved key', async () => {
    const identity = useIdentityStore()
    useAppPreferencesStore().adopt({ ...saved, security: { recoveryWordsRemindAfter: '2027-03-01T00:00:00.000Z' } })
    await settle()
    expect(identity.recoveryWordsRemindAfter).toBe('2027-03-01T00:00:00.000Z')

    identity.recoveryWordsSavedFor = 'key-1'
    await settle()
    expect(save).toHaveBeenCalledExactlyOnceWith({
      security: { recoveryWordsSavedFor: 'key-1', recoveryWordsRemindAfter: '2027-03-01T00:00:00.000Z' },
    })
  })

  it('reads an account that never saved its recovery words as unsaved, without writing that back', async () => {
    useAppPreferencesStore().adopt({ theme: {}, map: {}, general: {}, layerAppearances: {} })
    await settle()
    expect(useIdentityStore().recoveryWordsSavedFor).toBeNull()
    expect(save).not.toHaveBeenCalled()
  })

  it('saves a changed section whole, and only what suits any device', async () => {
    const mapStore = useMapStore()
    useAppPreferencesStore().adopt(saved)
    mapStore.settings.terrain3d = false
    await settle()
    expect(save).not.toHaveBeenCalled()

    mapStore.settings.basemap = 'hybrid'
    await settle()
    expect(save).toHaveBeenCalledOnce()
    const { map } = save.mock.calls[0][0]
    expect(map).toMatchObject({ basemap: 'hybrid', poiLabels: true })
    expect(map).not.toHaveProperty('terrain3d')
    expect(map).not.toHaveProperty('engine')
  })

  it('syncs when the compass shows in the map section', async () => {
    const mapStore = useMapStore()
    useAppPreferencesStore().adopt({ ...saved, map: { compass: 'never' } })
    await settle()
    expect(mapStore.controlSettings.compass).toBe('never')

    mapStore.controlSettings.compass = ControlVisibility.ALWAYS
    await settle()
    expect(save.mock.calls[0][0].map).toMatchObject({ compass: 'always' })

    useAppPreferencesStore().adopt({ ...saved, map: { compass: 'while-zooming' } })
    expect(mapStore.controlSettings.compass).toBe('always')
  })

  it("keeps the compass default out of the account until it's chosen", async () => {
    const mapStore = useMapStore()
    useAppPreferencesStore().adopt(saved)
    mapStore.settings.basemap = 'hybrid'
    await settle()
    expect(save.mock.calls[0][0].map).not.toHaveProperty('compass')

    mapStore.chooseCompass(ControlVisibility.NEVER)
    await settle()
    expect(save.mock.calls[1][0].map).toMatchObject({ compass: 'never' })
  })

  it('seeds the account with device values it never saved', async () => {
    useThemeStore().setAccentColor('cobalt')
    useAppPreferencesStore().adopt({ map: {}, layerAppearances: {}, security: {} })
    await settle()

    expect(save).toHaveBeenCalledOnce()
    const patch = save.mock.calls[0][0]
    expect(Object.keys(patch).sort()).toEqual(['general', 'theme'])
    expect(patch.theme).toMatchObject({ accentColor: 'cobalt' })
  })

  it("leaves a canvas's map settings out of the account", async () => {
    const mapStore = useMapStore()
    const store = useAppPreferencesStore()
    store.adopt(saved)
    mapStore.parkedSettings = { roadLabels: true, placeLabels: true }
    mapStore.settings.roadLabels = false
    await settle()
    expect(save).not.toHaveBeenCalled()

    store.adopt({ ...saved, map: { placeLabels: false, basemap: 'satellite' } })
    expect(mapStore.parkedSettings.placeLabels).toBe(false)
    expect(mapStore.settings.placeLabels).toBe(true)
    expect(mapStore.settings.basemap).toBe('satellite')
  })

  describe('a setting kept on this device', () => {
    const theme = { accentColor: 'teal', radius: 0, colorScheme: 'auto', uiTheme: 'parchment' }

    beforeEach(() => useDeviceOnlyStore().setDeviceOnly('app.theme.radius', true))

    it('keeps its own value when adopting the account', async () => {
      useThemeStore().setRadius(0.75)
      useAppPreferencesStore().adopt({ ...saved, theme: { radius: 0, accentColor: 'teal' } })
      await settle()

      expect(useThemeStore().radius).toBe(0.75)
      expect(useThemeStore().accentColor).toBe('teal')
    })

    it("saves the account's value for it, not this device's", async () => {
      useAppPreferencesStore().adopt({ ...saved, theme })
      useThemeStore().setRadius(1)
      await settle()
      expect(save).not.toHaveBeenCalled()

      useThemeStore().setAccentColor('cobalt')
      await settle()
      expect(save.mock.calls[0][0].theme).toMatchObject({ radius: 0, accentColor: 'cobalt' })
    })

    it("sends this device's value once it syncs again", async () => {
      useAppPreferencesStore().adopt({ ...saved, theme })
      useThemeStore().setRadius(1)
      await settle()
      expect(save).not.toHaveBeenCalled()

      useDeviceOnlyStore().setDeviceOnly('app.theme.radius', false)
      await settle()
      expect(save.mock.calls[0][0].theme).toMatchObject({ radius: 1 })
    })
  })

  it("keeps an edit it hasn't saved yet when another device's change arrives", async () => {
    const store = useAppPreferencesStore()
    store.adopt(saved)
    useThemeStore().setAccentColor('cobalt')
    store.adopt({ ...saved, theme: { accentColor: 'teal', radius: 1, colorScheme: 'dark', uiTheme: 'parchment' } })
    await settle()

    expect(useThemeStore().accentColor).toBe('cobalt')
    expect(save.mock.calls.at(-1)![0].theme).toMatchObject({ accentColor: 'cobalt' })
  })
})

