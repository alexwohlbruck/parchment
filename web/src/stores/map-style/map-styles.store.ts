import { computed, ref, shallowRef, watchEffect } from 'vue'
import { defineStore } from 'pinia'
import { useStorage } from '@vueuse/core'
import {
  customMapStyleId,
  isCustomMapStyleId,
  MAP_STYLE_IDS,
  MAP_STYLE_NAMES,
  type CustomMapStyleId,
  type MapStyleId,
} from '@/types/map.types'
import type { CustomMapStyle, MapStylePalette } from '@/types/map-style.types'
import type { FlavorId } from '@/lib/map-style/tokens'
import { themeFromPalette } from '@/lib/map-style/style-palette'
import { setCustomThemes } from '@/lib/map-style/themes'
import { useMapStore } from '@/stores/map/map.store'

/** A style being edited, drawn on the map in place of the chosen one until the editor closes. */
export interface MapStyleDraft {
  id: CustomMapStyleId
  palette: MapStylePalette
  /** The flavor being edited, when it isn't the one the app is in. */
  flavor: FlavorId | null
}

export const DRAFT_STYLE_ID = customMapStyleId('draft')

export const useMapStylesStore = defineStore('mapStyles', () => {
  const mapStore = useMapStore()

  // Persisted so a custom style draws on a cold or offline start.
  const styles = useStorage<CustomMapStyle[]>('map-styles', [])
  const draft = shallowRef<MapStyleDraft | null>(null)
  /** Bumps whenever a style's colours change under an id the map is already drawing. */
  const revision = ref(0)

  watchEffect(() => {
    const themes = Object.fromEntries(styles.value.map(s => [customMapStyleId(s.id), themeFromPalette(s.palette)]))
    if (draft.value) themes[draft.value.id] = themeFromPalette(draft.value.palette)
    setCustomThemes(themes)
    revision.value++
  })

  /** What the map draws: the draft while one is open, else the user's choice. */
  const shownStyle = computed<MapStyleId>(() => draft.value?.id ?? mapStore.settings.mapStyle)
  const shownFlavor = computed(() => draft.value?.flavor ?? null)

  /** Every style the map can draw, built-in first. */
  const options = computed<{ id: MapStyleId; name: string }[]>(() => [
    ...MAP_STYLE_IDS.map(id => ({ id, name: MAP_STYLE_NAMES[id] })),
    ...styles.value.map(s => ({ id: customMapStyleId(s.id), name: s.name })),
  ])

  const byStyleId = (id: MapStyleId) => styles.value.find(s => customMapStyleId(s.id) === id)

  function setStyles(list: CustomMapStyle[]) {
    styles.value = list
    const chosen = mapStore.settings.mapStyle
    if (isCustomMapStyleId(chosen) && !byStyleId(chosen)) mapStore.setMapStyle('charlotte')
  }

  function upsert(style: CustomMapStyle) {
    const i = styles.value.findIndex(s => s.id === style.id)
    styles.value = i < 0 ? [...styles.value, style] : styles.value.map((s, j) => (j === i ? style : s))
  }

  function remove(id: string) {
    styles.value = styles.value.filter(s => s.id !== id)
    if (mapStore.settings.mapStyle === customMapStyleId(id)) mapStore.setMapStyle('charlotte')
  }

  function clear() {
    styles.value = []
    draft.value = null
  }

  return { styles, draft, revision, shownStyle, shownFlavor, options, byStyleId, setStyles, upsert, remove, clear }
})
