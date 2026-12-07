import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { savedTripKey } from '@/lib/directions/saved-trip'
import type { SavedTrip } from '@/types/saved-trip.types'
import type { AccountScope } from '@/types/account-scope.types'

/**
 * Saved trips with their envelopes opened. Kept in memory only: a trip is
 * a record of where someone goes and when, so it never lands decrypted in
 * localStorage.
 */
export const useSavedTripsStore = defineStore('savedTrips', () => {
  const trips = ref<SavedTrip[]>([])
  const loaded = ref(false)

  const byKey = computed(() => {
    const map = new Map<string, SavedTrip>()
    for (const trip of trips.value) {
      if (trip.body) map.set(savedTripKey(trip.body.request, trip.body.trip), trip)
    }
    return map
  })

  function getById(id: string) {
    return trips.value.find(t => t.id === id)
  }

  function setTrips(next: SavedTrip[]) {
    trips.value = next
    loaded.value = true
  }

  function upsert(trip: SavedTrip) {
    const index = trips.value.findIndex(t => t.id === trip.id)
    if (index === -1) trips.value.unshift(trip)
    else trips.value[index] = trip
  }

  function remove(id: string) {
    trips.value = trips.value.filter(t => t.id !== id)
  }

  function clear() {
    trips.value = []
    loaded.value = false
  }

  return { trips, loaded, byKey, getById, setTrips, upsert, remove, clear }
})

export const savedTripsAccountScope: AccountScope = {
  storeId: useSavedTripsStore.$id,
  clear: () => useSavedTripsStore().clear(),
}
