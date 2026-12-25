import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { LayerType } from '@/types/map.types'
import type { MapStrategy } from '@/services/map/strategies/map-strategy'

const { layers, settled } = vi.hoisted(() => ({ layers: { layers: [] as object[] }, settled: vi.fn() }))
vi.mock('vue-router', () => ({ useRouter: () => ({ push: vi.fn() }) }))
vi.mock('@/stores/layers/layers.store', () => ({ useLayersStore: () => layers }))
vi.mock('@/stores/notes.store', () => ({
  useNotesStore: () => ({ visibleNotes: [], getNotesInBbox: () => [{ id: 7, lng: 0.05, lat: 0.05, status: 'open' }] }),
}))
vi.mock('@/services/notes.service', () => ({ useNotesService: () => ({ fetchNotesInBbox: async () => {} }) }))
vi.mock('@/lib/map/camera/view-settled', () => ({ onViewSettled: settled }))
vi.mock('@/services/map/marker-components', () => ({ markerComponent: () => ({}) }))

import { useNotesLayerService } from './notes-layer.service'

const host = () => ({
  mapInstance: {},
  markers: new Map(),
  getBounds: () => ({ west: 0, south: 0, east: 0.1, north: 0.1 }),
  hasMarker: () => false,
  addVueMarker: vi.fn(),
  removeMarkersByPrefix: vi.fn(),
})

beforeEach(() => {
  setActivePinia(createPinia())
  layers.layers = [{ type: LayerType.NOTES, visible: true }]
})

describe('notes layer', () => {
  it('moves over to the map of another engine', async () => {
    const stop = vi.fn()
    settled.mockReturnValue(stop)
    const service = useNotesLayerService()
    const [first, second] = [host(), host()]
    service.initializeNotesLayer(first as unknown as MapStrategy)
    service.initializeNotesLayer(first as unknown as MapStrategy)
    await vi.waitFor(() => expect(first.addVueMarker).toHaveBeenCalledOnce())

    service.initializeNotesLayer(second as unknown as MapStrategy)
    await vi.waitFor(() => expect(second.addVueMarker).toHaveBeenCalledOnce())
    expect(stop).toHaveBeenCalledOnce()
    expect(settled).toHaveBeenLastCalledWith(second.mapInstance, expect.any(Function))
    expect(first.addVueMarker).toHaveBeenCalledOnce()
  })
})
