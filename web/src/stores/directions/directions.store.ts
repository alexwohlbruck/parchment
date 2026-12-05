import { ref, computed, watch, shallowRef } from 'vue'
import { defineStore } from 'pinia'
import { tripSignature } from '@/lib/directions/trip-signature'
import { withTravelTimes, type TravelTimes } from '@/lib/directions/mode-estimates'
import { TripsResponse } from '@/types/directions.types'
import { OFFLINE_SOURCE_ID } from '@/lib/offline/offline-packages'
import { Waypoint } from '@/types/map.types'
import { RoutingPreferences, SelectedMode, TripView } from '@/types/trip.types'
import { getTimezoneWarning, type TimezoneWarning } from '@/lib/directions/timezone-warning'
import type { ModeKey, TripSort } from '@/lib/preferences/navigation-preferences'
import { useNavigationPreferencesStore } from '@/stores/preferences/navigation-preferences.store'
import { chosenJourney, type LegPlan } from '@/lib/directions/leg-plan'
import { PICKABLE_MODES, plannedMode, type ModeSelection, type PickableMode } from '@/lib/directions/mode-selection'

// Modes a user can actually select. A stored value outside this list — a mode
// since removed, or one currently hidden — falls back to 'multi' rather than
// being sent to the API, which rejects unknown modes.
export const SELECTABLE_MODES: readonly SelectedMode[] = [
  'multi',
  'walking',
  'driving',
  'biking',
  'transit',
]

export const useDirectionsStore = defineStore('directions', () => {
  const trips = ref<null | TripsResponse>(null)
  /** The search `trips` answers, and when it was planned; outlives the planner service between pages. */
  const plannedKey = ref('')
  const plannedAt = ref(0)
  const waypoints = ref<Waypoint[]>([
    {
      lngLat: null,
    },
    {
      lngLat: null,
    },
  ]) // List of locations to get directions for

  const loadSelectedMode = (): SelectedMode => {
    const stored = localStorage.getItem('selectedMode') as SelectedMode | null
    return stored && SELECTABLE_MODES.includes(stored) ? stored : 'multi'
  }

  const selectedMode = ref<SelectedMode>(loadSelectedMode())

  const loadModeMix = (): ModeSelection => {
    try {
      const stored = JSON.parse(localStorage.getItem('modeMix') ?? '[]')
      return Array.isArray(stored) ? PICKABLE_MODES.filter(mode => stored.includes(mode)) : []
    } catch {
      return []
    }
  }

  /** Two or more modes picked together. One mode, or every mode, is `selectedMode` alone. */
  const modeMix = ref<ModeSelection>(selectedMode.value === 'multi' ? loadModeMix() : [])

  /** The modes the rider picked; none means every mode. */
  const modeSelection = computed<ModeSelection>(() => {
    if (modeMix.value.length > 1) return modeMix.value
    const mode = selectedMode.value as PickableMode
    return PICKABLE_MODES.includes(mode) ? [mode] : []
  })

  function setModeSelection(selection: ModeSelection) {
    modeMix.value = selection.length > 1 ? selection : []
    selectedMode.value = plannedMode(selection)
  }

  const loadTripView = (): TripView =>
    localStorage.getItem('tripView') === 'list' ? 'list' : 'timeline'

  /** How suggestions are drawn: the time-scaled timeline, or a plain list. */
  const tripView = ref<TripView>(loadTripView())
  /** Suggestions under a heading per trip type, rather than one ranked list. */
  const groupTrips = ref(localStorage.getItem('groupTrips') === 'true')
  const navigationPreferences = useNavigationPreferencesStore()

  /** This search's own ranking; null follows the rider's default. */
  const sortPreference = ref<TripSort | null>(null)
  const effectiveSort = computed<TripSort>(
    () => sortPreference.value ?? navigationPreferences.sortPreference ?? 'balanced',
  )
  const departureTime = ref<string | null>(null) // ISO 8601 or null for "now"
  const isLoading = ref(false)
  const selectedTripId = ref<string | null>(null) // Track which trip is currently shown on map

  /** A trip with stops in between is planned a leg at a time: one entry per leg. */
  const legPlans = shallowRef<LegPlan[]>([])
  /** The leg whose options are listed. */
  const activeLeg = ref(0)
  /** Stops the rider has set off from with no time set, so the leg after is planned leaving now. */
  const leavingNow = ref<number[]>([])

  /** The trip as the rider will take it, so far as it has been chosen. */
  const journey = computed(() => {
    if (legPlans.value.length) return chosenJourney(legPlans.value)
    const options = trips.value?.trips
    return options?.find(trip => trip.id === selectedTripId.value)
      ?? options?.find(trip => trip.isRecommended)
      ?? options?.[0]
  })

  function setLegPlans(plans: LegPlan[]) {
    legPlans.value = plans
  }

  function clearLegs() {
    if (legPlans.value.length) legPlans.value = []
    activeLeg.value = 0
    if (leavingNow.value.length) leavingNow.value = []
  }

  /** Per-mode durations by `travelTimesKey`: from full plans, and from the cheaper estimates. */
  const plannedTimes = shallowRef(new Map<string, TravelTimes>())
  const estimatedTimes = shallowRef(new Map<string, TravelTimes>())

  function recordPlannedTimes(key: string, times: TravelTimes) {
    plannedTimes.value = withTravelTimes(plannedTimes.value, key, times)
  }

  function recordEstimatedTimes(key: string, times: TravelTimes) {
    estimatedTimes.value = withTravelTimes(estimatedTimes.value, key, times)
  }

  function modeKeyForSelected(m: SelectedMode): ModeKey {
    // 'multi' has no single mode — use biking's slice as the representative
    // request payload. Per-segment multi-mode prefs would need a backend change.
    return m === 'multi' ? 'biking' : (m as ModeKey)
  }

  const timezoneWarning = computed<TimezoneWarning | null>(() => {
    const destination = waypoints.value[waypoints.value.length - 1]
    if (!destination?.place?.timezone) return null
    const userTz = Intl.DateTimeFormat().resolvedOptions().timeZone
    return getTimezoneWarning(userTz, destination.place.timezone)
  })

  // Flat merged view for the backend wire format and existing consumers.
  const routingPreferences = computed<RoutingPreferences>(() => {
    const mk = modeKeyForSelected(selectedMode.value)
    return {
      ...navigationPreferences.routing.general,
      ...navigationPreferences.routing.mode[mk],
    } as RoutingPreferences
  })

  // Watch and save selected mode to localStorage
  watch(selectedMode, newVal => {
    localStorage.setItem('selectedMode', newVal)
    // Set elsewhere to a single mode, which no mix contains.
    if (newVal !== 'multi') modeMix.value = []
  })

  watch(modeMix, mix => {
    localStorage.setItem('modeMix', JSON.stringify(mix))
  })

  watch(tripView, newVal => {
    localStorage.setItem('tripView', newVal)
  })

  watch(groupTrips, newVal => {
    localStorage.setItem('groupTrips', String(newVal))
  })

  /** `keepSelection` carries the selected itinerary over to its re-planned copy. */
  function setTrips(trips_: TripsResponse, { keepSelection = false } = {}) {
    const previous = keepSelection ? trips.value?.trips.find(trip => trip.id === selectedTripId.value) : undefined
    trips.value = trips_
    if (!trips_.trips.length) return
    const signature = previous && tripSignature(previous.segments)
    const kept = signature ? trips_.trips.find(trip => tripSignature(trip.segments) === signature) : undefined
    setSelectedTripId((kept ?? trips_.trips.find(trip => trip.isRecommended) ?? trips_.trips[0]).id)
  }

  /** Drops trips that can no longer be taken, keeping a selection that survives. */
  function removeTrips(ids: ReadonlySet<string>) {
    if (!trips.value) return
    const kept = trips.value.trips.filter(trip => !ids.has(trip.id))
    trips.value = { ...trips.value, trips: kept }
    if (selectedTripId.value && ids.has(selectedTripId.value)) {
      setSelectedTripId((kept.find(trip => trip.isRecommended) ?? kept[0])?.id ?? null)
    }
  }

  function setPlanned(key: string) {
    plannedKey.value = key
    plannedAt.value = Date.now()
  }

  function unsetTrips() {
    trips.value = null
    plannedKey.value = ''
    selectedTripId.value = null
  }

  function setSelectedTripId(tripId: string | null) {
    selectedTripId.value = tripId
  }

  function setWaypoint(index: number, waypoint: Waypoint) {
    if (index >= waypoints.value.length) {
      waypoints.value.push(waypoint)
    } else {
      waypoints.value[index] = waypoint
    }
  }

  function setWaypoints(waypoints_: Waypoint[]) {
    waypoints.value = waypoints_
  }

  function removeWaypoint(index: number) {
    waypoints.value.splice(index, 1)
  }

  function setLoading(loading: boolean) {
    isLoading.value = loading
  }

  /** Planned on the device from a saved area, with no live traffic, delays or closures. */
  const plannedOffline = computed(() => !!trips.value?.metadata?.providers?.includes(OFFLINE_SOURCE_ID))

  return {
    trips,
    plannedOffline,
    plannedKey,
    plannedAt,
    waypoints,
    selectedMode,
    tripView,
    groupTrips,
    sortPreference,
    effectiveSort,
    departureTime,
    isLoading,
    selectedTripId,
    timezoneWarning,
    routingPreferences,
    modeMix,
    modeSelection,
    setModeSelection,
    legPlans,
    activeLeg,
    leavingNow,
    journey,
    setLegPlans,
    clearLegs,
    plannedTimes,
    estimatedTimes,
    recordPlannedTimes,
    recordEstimatedTimes,
    setTrips,
    unsetTrips,
    setPlanned,
    removeTrips,
    setSelectedTripId,
    setWaypoint,
    setWaypoints,
    removeWaypoint,
    setLoading,
  }
})
