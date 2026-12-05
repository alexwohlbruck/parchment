import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useDirectionsStore } from '@/stores/directions/directions.store'
import { useDirectionsService } from '@/services/directions/directions.service'
import { waypointLabel } from '@/lib/directions/waypoint-label'
import { AppRoute } from '@/router/app-route'

/**
 * The leg after the one being looked at or travelled, while it is still
 * waiting for the rider to say when they leave.
 */
export function useOnwardLeg() {
  const store = useDirectionsStore()
  const directionsService = useDirectionsService()
  const router = useRouter()

  const leg = computed(() => {
    const next = store.activeLeg + 1
    return store.legPlans[next]?.status === 'waiting' ? next : null
  })

  /** Where that leg goes. */
  const destination = computed(() => {
    if (leg.value === null) return null
    const stop = store.waypoints.filter(wp => wp.lngLat)[leg.value + 1]
    return stop ? waypointLabel(stop) : null
  })

  /**
   * Back to directions on that leg: planned leaving now, from navigation on
   * arrival, which it replaces; or waiting for a time, from the trip page.
   */
  function plan({ leavingNow = false } = {}) {
    if (leg.value === null) return
    if (!leavingNow) {
      store.activeLeg = leg.value
      return router.push({ name: AppRoute.DIRECTIONS })
    }
    directionsService.leaveNow(leg.value)
    return router.replace({ name: AppRoute.DIRECTIONS })
  }

  return { destination, plan }
}
