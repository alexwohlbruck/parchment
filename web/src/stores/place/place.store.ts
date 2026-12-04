import { defineStore } from 'pinia'
import { ref } from 'vue'
import type { Place } from '@/types/place.types'

/** The place the panel is showing, and whether its details are being fetched. */
export const usePlaceStore = defineStore('place', () => {
  const currentPlace = ref<Partial<Place> | null>(null)
  const loading = ref(false)

  return { currentPlace, loading }
})
