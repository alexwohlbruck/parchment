import { computed, watch, toRaw } from 'vue'
import { useRouter } from 'vue-router'
import { AppRoute } from '@/router/app-route'
import { useNotesStore } from '@/stores/notes.store'
import { parseBbox } from '@/lib/notes/note-tiles'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useNotesService } from '@/services/notes.service'
import { LayerType } from '@/types/map.types'
import type { MapStrategy } from '@/services/map/strategies/map-strategy'
import { markerComponent } from '@/services/map/marker-components'
import type { OsmNote } from '@/types/notes.types'
import { onViewSettled } from '@/lib/map/camera/view-settled'

const NOTE_MARKER_PREFIX = 'note-'
const OSM_MAX_BBOX_AREA = 25 // square degrees
const markerNoteStatus = new Map<string, string>()

function isBboxTooLarge(bounds: { north: number; south: number; east: number; west: number }): boolean {
  const width = Math.abs(bounds.east - bounds.west)
  const height = Math.abs(bounds.north - bounds.south)
  return width * height > OSM_MAX_BBOX_AREA
}

export function useNotesLayerService() {
  let mapStrategy: MapStrategy
  let load: (() => void) | null = null
  let stopWatching: (() => void) | null = null
  const router = useRouter()

  /** Called for every new style, and for the new map after a change of engine. */
  function initializeNotesLayer(strategy: MapStrategy) {
    if (!strategy || strategy === mapStrategy) return
    mapStrategy = strategy
    markerNoteStatus.clear()
    load ??= initializeReactivity()
    stopWatching?.()
    stopWatching = onViewSettled(strategy.mapInstance, load)
    load()
  }

  /** Returns what loads and shows the notes in view, while the layer is on. */
  function initializeReactivity() {
    const notesStore = useNotesStore()
    const notesService = useNotesService()
    const layersStore = useLayersStore()

    // Notes draw as markers rather than a map layer, so there is nothing on
    // the style to toggle — the layer row exists purely to drive this flag.
    // Removing the layer from the library turns notes off with it.
    const isLayerVisible = computed(
      () =>
        layersStore.layers.find(l => l.type === LayerType.NOTES)?.visible ??
        false,
    )

    function getCurrentViewportBbox(): string | null {
      const bounds = mapStrategy.getBounds()
      if (!bounds || isBboxTooLarge(bounds)) return null
      return `${bounds.west},${bounds.south},${bounds.east},${bounds.north}`
    }

    function showNotesForCurrentView() {
      const bbox = getCurrentViewportBbox()
      if (!bbox) {
        mapStrategy.removeMarkersByPrefix(NOTE_MARKER_PREFIX)
        return
      }
      const visibleNotes = notesStore.getNotesInBbox(parseBbox(bbox))
      updateNoteMarkers(mapStrategy, visibleNotes, router)
    }

    async function loadAndShowNotes() {
      const bbox = getCurrentViewportBbox()
      if (!bbox) {
        mapStrategy.removeMarkersByPrefix(NOTE_MARKER_PREFIX)
        return
      }
      await notesService.fetchNotesInBbox(bbox)
      showNotesForCurrentView()
    }

    // Watch layer visibility
    watch(
      isLayerVisible,
      visible => {
        if (visible) {
          loadAndShowNotes()
        } else {
          mapStrategy.removeMarkersByPrefix(NOTE_MARKER_PREFIX)
          markerNoteStatus.clear()
        }
      },
    )

    // Watch notes data changes (e.g. status updates from detail panel)
    watch(
      () => notesStore.visibleNotes,
      () => {
        if (!isLayerVisible.value) return
        showNotesForCurrentView()
      },
      { deep: true },
    )

    return () => {
      if (isLayerVisible.value) void loadAndShowNotes()
    }
  }

  function updateNoteMarkers(
    mapStrategy: MapStrategy,
    notes: OsmNote[],
    router: ReturnType<typeof useRouter>,
  ) {
    if (!mapStrategy) return

    // Remove stale markers
    const currentNoteIds = new Set(notes.map(n => `${NOTE_MARKER_PREFIX}${n.id}`))
    const existingMarkerIds: string[] = []
    mapStrategy.markers.forEach((_, id) => {
      if (id.startsWith(NOTE_MARKER_PREFIX)) {
        existingMarkerIds.push(id)
      }
    })
    for (const markerId of existingMarkerIds) {
      if (!currentNoteIds.has(markerId)) {
        mapStrategy.removeMarker(markerId)
        markerNoteStatus.delete(markerId)
      }
    }

    // Add/update markers
    for (const note of notes) {
      const markerId = `${NOTE_MARKER_PREFIX}${note.id}`
      const existingStatus = markerNoteStatus.get(markerId)
      if (mapStrategy.hasMarker(markerId) && existingStatus === note.status) continue

      // Remove and re-create if status changed
      if (mapStrategy.hasMarker(markerId)) {
        mapStrategy.removeMarker(markerId)
      }
      markerNoteStatus.set(markerId, note.status)

      mapStrategy.addVueMarker(
        markerId,
        { lng: note.lng, lat: note.lat },
        markerComponent('note'),
        {
          note: toRaw(note),
          onClick: (_note: OsmNote) => {
            router.push({ name: AppRoute.NOTE, params: { id: String(_note.id) } })
          },
        },
      )
    }
  }

  return {
    initializeNotesLayer,
  }
}
