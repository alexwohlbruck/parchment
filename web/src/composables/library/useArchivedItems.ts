import { computed } from 'vue'
import { useCollectionsStore } from '@/stores/library/collections.store'
import { useRoutesStore } from '@/stores/library/routes.store'
import { useCanvasesStore } from '@/stores/library/canvases.store'
import { useSavedTripsStore } from '@/stores/library/saved-trips.store'
import { useLayersStore } from '@/stores/layers/layers.store'

export type ArchiveKind = 'collections' | 'routes' | 'layers' | 'canvases' | 'trips'

/** What the user has archived, per library tab. */
export function useArchivedItems() {
  const collectionsStore = useCollectionsStore()
  const routesStore = useRoutesStore()
  const canvasesStore = useCanvasesStore()
  const layersStore = useLayersStore()
  const savedTripsStore = useSavedTripsStore()

  const collections = computed(() => collectionsStore.collections.filter(c => c.archivedAt))
  const routes = computed(() => routesStore.routes.filter(r => r.archivedAt))
  const canvases = computed(() => canvasesStore.canvases.filter(c => c.archivedAt))
  const layers = computed(() => layersStore.archivedItems)
  const trips = computed(() => savedTripsStore.trips.filter(t => t.archivedAt))

  const counts = computed<Record<ArchiveKind, number>>(() => ({
    collections: collections.value.length,
    routes: routes.value.length,
    layers: layers.value.length,
    canvases: canvases.value.length,
    trips: trips.value.length,
  }))

  return { collections, routes, canvases, layers, trips, counts }
}
