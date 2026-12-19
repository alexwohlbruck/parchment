import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import type { OsmNote } from '@/types/notes.types'
import {
  type Bbox,
  bboxToString,
  getTilesForBbox,
  tileToBbox,
} from '@/lib/notes/note-tiles'
import { withoutBlockedNotes } from '@server/lib/moderation/author-key'
import { useBlocksStore } from '@/stores/moderation/blocks.store'

const CACHE_TTL = 24 * 60 * 60 * 1000 // 24 hours
const CACHE_KEY = 'notes-cache'
const MAX_CACHED_NOTES = 500

interface NotesCache {
  notes: Record<number, OsmNote>
  loadedTiles: Record<string, number> // tile key → timestamp
  updatedAt: number
}

function loadCache(): NotesCache {
  try {
    const raw = localStorage.getItem(CACHE_KEY)
    if (!raw) return { notes: {}, loadedTiles: {}, updatedAt: 0 }
    const cache: NotesCache = JSON.parse(raw)
    if (Date.now() - cache.updatedAt > CACHE_TTL) {
      localStorage.removeItem(CACHE_KEY)
      return { notes: {}, loadedTiles: {}, updatedAt: 0 }
    }
    return cache
  } catch {
    return { notes: {}, loadedTiles: {}, updatedAt: 0 }
  }
}

function saveCache(cache: NotesCache) {
  cache.updatedAt = Date.now()
  try {
    localStorage.setItem(CACHE_KEY, JSON.stringify(cache))
  } catch {
    localStorage.removeItem(CACHE_KEY)
  }
}

export const useNotesStore = defineStore('notes', () => {
  const cache = loadCache()

  const notes = ref<OsmNote[]>(Object.values(cache.notes))
  const selectedNoteId = ref<number | null>(null)
  const isLoading = ref(false)
  const lastBbox = ref<string | null>(null)
  const loadedTiles = ref<Record<string, number>>(cache.loadedTiles)
  const blocksStore = useBlocksStore()
  /** Notes without those opened by blocked mappers, nor blocked mappers' comments. */
  const visibleNotes = computed(() => withoutBlockedNotes(notes.value, blocksStore.blockedKeys, blocksStore.reportedKeys))
  const selectedNote = computed(() => {
    if (selectedNoteId.value === null) return null
    return visibleNotes.value.find(note => note.id === selectedNoteId.value) ?? null
  })

  /**
   * Given a viewport bbox, returns tiles that need fetching,
   * each with its own bbox string for individual API calls.
   */
  function getUnloadedTileBboxes(viewportBbox: Bbox): string[] {
    const now = Date.now()
    const tiles = getTilesForBbox(viewportBbox)
    return tiles
      .filter(tile => {
        const ts = loadedTiles.value[tile]
        if (!ts) return true
        return now - ts > CACHE_TTL
      })
      .map(tile => bboxToString(tileToBbox(tile)))
  }

  function markTilesLoaded(fetchedBbox: Bbox) {
    const now = Date.now()
    const tiles = getTilesForBbox(fetchedBbox)
    for (const tile of tiles) {
      loadedTiles.value[tile] = now
    }
    // Prune expired tiles
    for (const key of Object.keys(loadedTiles.value)) {
      if (now - loadedTiles.value[key] > CACHE_TTL) {
        delete loadedTiles.value[key]
      }
    }
    persistCache()
  }

  function mergeNotes(incoming: OsmNote[]) {
    const noteMap = new Map(notes.value.map(n => [n.id, n]))
    for (const note of incoming) {
      noteMap.set(note.id, note)
    }

    // Enforce cap: keep newest notes by createdAt, evict oldest
    let allNotes = Array.from(noteMap.values())
    if (allNotes.length > MAX_CACHED_NOTES) {
      allNotes.sort((a, b) =>
        new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime()
      )
      allNotes = allNotes.slice(0, MAX_CACHED_NOTES)
    }

    notes.value = allNotes
    persistCache()
  }

  function updateNote(updatedNote: OsmNote) {
    const index = notes.value.findIndex(n => n.id === updatedNote.id)
    if (index !== -1) {
      notes.value[index] = updatedNote
    } else {
      notes.value.push(updatedNote)
      // Enforce cap after adding
      if (notes.value.length > MAX_CACHED_NOTES) {
        notes.value.sort((a, b) =>
          new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime()
        )
        notes.value = notes.value.slice(0, MAX_CACHED_NOTES)
      }
    }
    persistCache()
  }

  function persistCache() {
    const noteMap: Record<number, OsmNote> = {}
    for (const note of notes.value) {
      noteMap[note.id] = note
    }
    saveCache({
      notes: noteMap,
      loadedTiles: loadedTiles.value,
      updatedAt: Date.now(),
    })
  }

  function clearCache() {
    notes.value = []
    loadedTiles.value = {}
    localStorage.removeItem(CACHE_KEY)
  }

  /** Get cached notes that fall within a given bbox */
  function getNotesInBbox(bbox: Bbox): OsmNote[] {
    return visibleNotes.value.filter(
      n => n.lng >= bbox.west && n.lng <= bbox.east && n.lat >= bbox.south && n.lat <= bbox.north,
    )
  }

  return {
    notes,
    visibleNotes,
    selectedNoteId,
    selectedNote,
    isLoading,
    lastBbox,
    getUnloadedTileBboxes,
    markTilesLoaded,
    mergeNotes,
    updateNote,
    getNotesInBbox,
    clearCache,
  }
})
