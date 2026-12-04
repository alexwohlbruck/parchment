import { computed, onScopeDispose, ref, shallowRef, watch, type Ref } from 'vue'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { useNavigationPreferencesStore } from '@/stores/preferences/navigation-preferences.store'
import { rideStops, walksToStop } from '@/lib/guidance/transit-progress'
import { exitStops, runChoices } from '@/lib/guidance/run-choices'
import { stopKey } from '@/lib/guidance/transit-progress'
import { requestReroute, type RerouteSegment } from '@/services/guidance/reroute.service'
import type { CandidateSet } from '@/lib/guidance/vehicle-switch'
import { fetchVehicleCandidates } from '@/services/guidance/vehicle-candidates.service'
import { guidanceClock } from '@/services/guidance/guidance-clock'

const REFRESH_MS = 30_000
/** How far ahead the rider may look for a later run. */
const AHEAD_MS = 60 * 60_000

/**
 * The runs the rider could take on ride `segmentIndex` instead of the booked one.
 * Fetched as soon as the ride is pickable and kept fresh while it is; `open` refetches a stale list at once.
 */
export function useRunChoices(segmentIndex: Ref<number | null>, toStopSec: Ref<number>, open: Ref<boolean>) {
  const guidance = useGuidanceStore()
  const navigationPreferences = useNavigationPreferencesStore()
  const set = shallowRef<CandidateSet | null>(null)
  /** Walks to the destination from stops before the planned one, by stop key; null once one can't be had. */
  const walks = shallowRef(new Map<string, RerouteSegment | null>())
  const loading = ref(false)
  let fetchedAt = 0
  let latest = 0
  let timer: ReturnType<typeof setInterval> | null = null

  async function load() {
    const index = segmentIndex.value
    const segment = index != null ? guidance.segments[index] : null
    if (!segment) return
    const request = ++latest
    loading.value = true
    fetchedAt = Date.now()
    try {
      const now = guidanceClock.now()
      const fresh = await fetchVehicleCandidates(segment, now, now + AHEAD_MS)
      if (request === latest && fresh) set.value = fresh
    } finally {
      if (request === latest) loading.value = false
    }
  }

  function stopRefreshing() {
    if (timer) clearInterval(timer)
    timer = null
  }

  const ride = () => (segmentIndex.value != null ? guidance.segments[segmentIndex.value] : null)
  watch(
    [segmentIndex, ride],
    ([index]) => {
      stopRefreshing()
      set.value = null
      walks.value = new Map()
      fetchedAt = 0
      if (index == null) return
      void load()
      timer = setInterval(() => void load(), REFRESH_MS)
    },
    { immediate: true },
  )

  watch(open, isOpen => {
    if (isOpen && Date.now() - fetchedAt > REFRESH_MS) void load()
  })
  onScopeDispose(stopRefreshing)

  const alightStop = computed(() => {
    const index = segmentIndex.value
    const segment = ride()
    return guidance.route && segment && index != null ? rideStops(guidance.route, index, segment).at(-1)?.key ?? null : null
  })

  /** The ride's last segment walk, when getting off early is an option at all. */
  const finalWalk = computed(() => {
    const index = segmentIndex.value
    const segments = guidance.segments
    const walk = index != null ? segments[index + 1] : null
    return walk?.mode === 'walking' && index! + 2 === segments.length ? walk : null
  })

  watch([set, alightStop], () => {
    const destination = finalWalk.value?.geometry?.at(-1)
    const segment = ride()
    if (!set.value || !destination || !segment) return
    const stops = new Map((segment.intermediateStops ?? []).map(stop => [stopKey(stop), stop]))
    for (const key of exitStops(set.value, alightStop.value)) {
      const location = stops.get(key)?.location
      if (!location || walks.value.has(key)) continue
      walks.value = new Map(walks.value).set(key, null)
      void requestReroute({ position: location, heading: null, destination, mode: 'walking' })
        .catch(() => null)
        .then(walk => {
          if (walk && ride() === segment) walks.value = new Map(walks.value).set(key, walk)
        })
    }
  })

  const choices = computed(() => {
    const segment = ride()
    const index = segmentIndex.value
    if (!set.value || !segment || index == null) return []
    const onFoot = !!guidance.route && walksToStop(guidance.route, index)
    return runChoices({
      set: set.value,
      bookedTripId: segment.tripId,
      bookedMs: new Date(segment.startTime ?? 0).getTime(),
      alightStop: alightStop.value,
      nowMs: guidance.clockMs,
      toStopSec: toStopSec.value,
      runFactor: onFoot ? navigationPreferences.runPace : null,
      walkSec: finalWalk.value?.duration ?? null,
      walks: new Map([...walks.value].map(([key, walk]) => [key, walk?.duration ?? null])),
    })
  })

  return { choices, walks, known: computed(() => set.value?.known ?? []), loading }
}
