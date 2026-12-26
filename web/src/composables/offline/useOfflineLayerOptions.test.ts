import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ref } from 'vue'
import { BASEMAP_OPTION_ID } from '@/lib/offline/layer-options'
import { MapEngine } from '@/types/map.types'
import { useOfflineLayerOptions } from './useOfflineLayerOptions'

const { settings, map, mayUse } = vi.hoisted(() => ({
  settings: { engine: '', terrain3d: false },
  map: { getStyle: vi.fn(), getSource: vi.fn(), engine: undefined as { sources: () => object[] } | undefined },
  mayUse: { value: false },
}))
vi.mock('@/lib/api', () => ({ api: { defaults: { baseURL: 'https://api.test' } } }))
vi.mock('@/stores/map/map.store', () => ({ useMapStore: () => ({ settings }) }))
vi.mock('@/stores/layers/layers.store', () => ({ useLayersStore: () => ({ userLayers: [], allLayerGroups: [] }) }))
vi.mock('@/services/map/map.service', () => ({
  useMapService: () => ({ isMapReady: ref(true), mapStrategy: { mapInstance: map }, canUseResselEngine: mayUse }),
}))
vi.mock('@/services/transit/portolan/portolan-client.service', () => ({
  ensureMerged: async () => [],
  ensureRegions: async () => [],
  proxyBase: () => 'https://api.test/proxy/portolan',
}))

const drawn = {
  version: 8,
  sources: { basemap: { type: 'vector', tiles: ['https://api.test/basemap/{z}/{x}/{y}'], minzoom: 0, maxzoom: 14 } },
  layers: [{ id: 'water', type: 'fill', source: 'basemap', 'source-layer': 'water' }],
}
const basemapTiles = (savedForRessel?: boolean) =>
  useOfflineLayerOptions(savedForRessel).options.value.find(o => o.id === BASEMAP_OPTION_ID)?.sources.flatMap(s => s.tiles) ?? []
const hasRoads = (tiles: string[]) => tiles.some(tile => tile.includes('/osm_roads/'))

beforeEach(() => {
  settings.engine = MapEngine.MAPLIBRE
  mayUse.value = false
  map.engine = undefined
  map.getStyle.mockReturnValue(drawn)
})

describe('useOfflineLayerOptions', () => {
  it('offers what MapLibre draws, and nothing for Ressel', () => {
    expect(basemapTiles()).toEqual(drawn.sources.basemap.tiles)
    mayUse.value = true
    expect(basemapTiles()).toEqual(drawn.sources.basemap.tiles)
  })

  it('offers the same without the permission, even with Ressel saved', () => {
    settings.engine = MapEngine.RESSEL
    expect(basemapTiles(true)).toEqual(drawn.sources.basemap.tiles)
  })

  it('offers the basemap both engines draw while Ressel, which has no style, is on', () => {
    settings.engine = MapEngine.RESSEL
    mayUse.value = true
    map.getStyle.mockReturnValue(undefined)
    const tiles = basemapTiles()
    expect(tiles.some(tile => tile.includes('/basemap/'))).toBe(true)
    expect(hasRoads(tiles)).toBe(true)
  })

  it('asks the running engine for sets of its own that the app does not know', () => {
    settings.engine = MapEngine.RESSEL
    mayUse.value = true
    const hasNew = () => basemapTiles().includes('https://api.test/proxy/barrelman/fountains/{z}/{x}/{y}')
    map.engine = { sources: () => [{ name: 'fountains', part: 'objects', minZoom: 16, maxZoom: 16 }] }
    expect(hasNew()).toBe(true)
    map.engine = { sources: () => { throw new Error('the graphics are away') } }
    expect(hasNew()).toBe(false)
    expect(hasRoads(basemapTiles())).toBe(true)
  })

  it('keeps an area saved for Ressel complete when edited on MapLibre', () => {
    mayUse.value = true
    expect(hasRoads(basemapTiles(true))).toBe(true)
  })
})
