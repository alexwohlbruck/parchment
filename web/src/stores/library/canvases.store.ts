import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { useStorage } from '@vueuse/core'
import type { Canvas } from '@/types/canvas.types'
import { keepOfflineRows, replaceOfflineRow } from '@/lib/sync/offline-rows'
import type { AccountScope } from '@/types/account-scope.types'
import { useAuthStore } from '@/stores/auth.store'
import { persistSealed } from '@/services/storage/sealed-state.service'

/** Canvases the user has built, decrypted, kept sealed on this device so they open offline. */
export const useCanvasesStore = defineStore('canvases', () => {
  const authStore = useAuthStore()
  const canvases = ref<Canvas[]>([])
  persistSealed({
    storageKey: 'canvases',
    state: canvases,
    userId: () => authStore.me?.id,
    isEmpty: list => list.length === 0,
    merge: keepOfflineRows,
  })

  /**
   * Which canvases are drawn on the main map. Client-only and per-device:
   * a canvas being on the map is a view preference, not a property of the
   * canvas, and it should not follow the user to another browser.
   */
  const activeCanvasIds = useStorage<string[]>('canvases-active', [])

  /**
   * The canvas currently open in the editor. The editor draws its own working
   * copy, so the main map skips this one — otherwise both would render the
   * same layer ids and fight over them.
   */
  const editingCanvasId = ref<string | null>(null)

  const getCanvasById = computed(
    () => (id: string) => canvases.value.find(c => c.id === id),
  )

  const activeCanvases = computed(() =>
    activeCanvasIds.value
      .filter(id => id !== editingCanvasId.value)
      .map(id => canvases.value.find(c => c.id === id))
      .filter((c): c is Canvas => !!c),
  )

  function setCanvases(next: Canvas[]) {
    canvases.value = keepOfflineRows(canvases.value, next)
  }

  function replaceCanvas(oldId: string, canvas: Canvas) {
    canvases.value = replaceOfflineRow(canvases.value, oldId, canvas)
    activeCanvasIds.value = [
      ...new Set(activeCanvasIds.value.map(id => (id === oldId ? canvas.id : id))),
    ]
  }

  function upsertCanvas(canvas: Canvas) {
    const index = canvases.value.findIndex(c => c.id === canvas.id)
    if (index !== -1) canvases.value[index] = canvas
    else canvases.value.unshift(canvas)
  }

  function removeCanvas(id: string) {
    canvases.value = canvases.value.filter(c => c.id !== id)
    activeCanvasIds.value = activeCanvasIds.value.filter(x => x !== id)
  }

  function setActive(id: string, active: boolean) {
    const without = activeCanvasIds.value.filter(x => x !== id)
    activeCanvasIds.value = active ? [...without, id] : without
  }

  function isActive(id: string) {
    return activeCanvasIds.value.includes(id)
  }

  function clearCache() {
    canvases.value = []
    activeCanvasIds.value = []
  }

  return {
    canvases,
    activeCanvasIds,
    editingCanvasId,
    activeCanvases,
    getCanvasById,
    setCanvases,
    upsertCanvas,
    replaceCanvas,
    removeCanvas,
    setActive,
    isActive,
    clearCache,
  }
})

export const canvasesAccountScope: AccountScope = {
  storageKeys: ['canvases', 'canvases-active'],
  storeId: useCanvasesStore.$id,
  clear: () => useCanvasesStore().clearCache(),
}
