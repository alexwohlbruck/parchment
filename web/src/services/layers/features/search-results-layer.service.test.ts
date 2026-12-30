import { createPinia, setActivePinia } from 'pinia'
import { nextTick, reactive } from 'vue'
import { expect, it, vi } from 'vitest'
import type { MapStrategy } from '@/services/map/strategies/map-strategy'

const search = reactive({ filteredSearchResults: [] as object[], hoveredPlaceId: null as string | null })
vi.mock('@/stores/search.store', () => ({ useSearchStore: () => search }))
vi.mock('vue-router', () => ({ useRouter: () => ({ push: vi.fn() }) }))
vi.mock('@/services/map/marker-components', () => ({ markerComponent: () => ({}) }))

import { useSearchResultsLayerService } from './search-results-layer.service'

function fakeMap() {
  const setData = vi.fn()
  const strategy = {
    mapInstance: { getSource: () => ({ setData }), getLayer: () => undefined, getStyle: () => ({ layers: [] }), setLayoutProperty: vi.fn() },
    addLayer: vi.fn(), removeLayer: vi.fn(), removeSource: vi.fn(), removeMarker: vi.fn(), addVueMarker: vi.fn(), markers: new Map(),
    toggleLayerVisibility: vi.fn(),
  }
  return { strategy: strategy as unknown as MapStrategy, setData }
}

it('leaves a closed map alone once another has taken its place', async () => {
  setActivePinia(createPinia())
  const service = useSearchResultsLayerService()
  const [closed, open] = [fakeMap(), fakeMap()]
  service.initializeSearchResultsLayer(closed.strategy)
  service.removeSearchResultsLayer(closed.strategy)
  service.initializeSearchResultsLayer(open.strategy)
  closed.setData.mockClear()
  open.setData.mockClear()

  search.filteredSearchResults = [{ id: 'node/1', name: { value: 'Cafe' }, placeType: { value: 'Cafe' }, geometry: { value: { center: { lat: 35, lng: -80 } } } }]
  await nextTick()

  expect(open.setData).toHaveBeenCalledTimes(1)
  expect(closed.setData).not.toHaveBeenCalled()
})
