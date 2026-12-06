import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import type { Route } from '@/types/routes.types'
import { keepOfflineRows, replaceOfflineRow } from '@/lib/sync/offline-rows'
import type { AccountScope } from '@/types/account-scope.types'
import { useAuthStore } from '@/stores/auth.store'
import { persistSealed } from '@/services/storage/sealed-state.service'

/** Saved routes, decrypted, kept sealed on this device so the library opens offline. */
export const useRoutesStore = defineStore('routes', () => {
  const authStore = useAuthStore()
  const routes = ref<Route[]>([])
  persistSealed({
    storageKey: 'routes',
    state: routes,
    userId: () => authStore.me?.id,
    isEmpty: list => list.length === 0,
    merge: keepOfflineRows,
  })

  const getRouteById = computed(() => {
    return (id: string) => routes.value.find((r) => r.id === id)
  })

  function setRoutes(newRoutes: Route[]) {
    routes.value = keepOfflineRows(routes.value, newRoutes)
  }

  function replaceRoute(oldId: string, route: Route) {
    routes.value = replaceOfflineRow(routes.value, oldId, route)
  }

  function upsertRoute(route: Route) {
    const index = routes.value.findIndex((r) => r.id === route.id)
    if (index !== -1) {
      routes.value[index] = route
    } else {
      routes.value.unshift(route)
    }
  }

  function removeRoute(id: string) {
    routes.value = routes.value.filter((r) => r.id !== id)
  }

  function clear() {
    routes.value = []
  }

  return {
    routes,
    getRouteById,
    setRoutes,
    upsertRoute,
    replaceRoute,
    removeRoute,
    clear,
  }
})

export const routesAccountScope: AccountScope = {
  storageKeys: ['routes'],
  storeId: useRoutesStore.$id,
  clear: () => useRoutesStore().clear(),
}
