import { defineStore } from 'pinia'
import { computed, ref, shallowRef } from 'vue'
import type {
  RouteMode,
  RoutePathMode,
  RoutePreferences,
  RouteScheme,
  RouteWaypoint,
  RouteSegment,
  RouteStats,
} from '@/types/routes.types'
import { routeTurnarounds } from '@/lib/library/route-turnarounds'
import * as routeWaypoints from '@/lib/library/route-waypoints'

/**
 * Route builder state — the interactive "Create a Custom Route" canvas.
 *
 * Waypoints are the user's dropped points; `geometry`/`segments`/`stats` are
 * the snapped path the routing engine returns (set by the builder service,
 * which watches `waypoints` + `mode`).
 *
 * Undo/redo follows the standard past/present/future command-stack pattern.
 * Only the *user intent* (waypoints, mode, preferences) is journaled — the routed
 * geometry is derived and recomputed on demand, so it never enters history.
 * Every mutating action calls `record()` to snapshot the pre-mutation state
 * before applying its change, which clears the redo stack.
 */

interface BuilderSnapshot {
  waypoints: RouteWaypoint[]
  mode: RouteMode
  preferences: RoutePreferences
}

/** What a saved route or a preview hands the builder. */
interface LoadedRoute {
  mode: RouteMode
  scheme: RouteScheme
  waypoints: RouteWaypoint[]
  geometry: Array<[number, number]>
  elevation?: number[]
  segments?: RouteSegment[]
  stats?: RouteStats | null
  preferences?: RoutePreferences
  /** A route saved before legs had their own mode is drawn as a whole. */
  pathMode?: RoutePathMode
}

const MAX_HISTORY = 100

export const useRouteBuilderStore = defineStore('route-builder', () => {
  const isActive = ref(false)
  // Set when editing an existing saved route (vs creating a new one).
  const editingRouteId = ref<string | null>(null)
  const scheme = ref<RouteScheme>('server-key')
  // Read-only preview (detail view): line renders, markers are static, no
  // click-to-add. The detail view never attaches the map click listener.
  const readOnly = ref(false)

  const mode = ref<RouteMode>('walking')
  const waypoints = ref<RouteWaypoint[]>([])
  const preferences = ref<RoutePreferences>({})
  // How new legs are drawn. A drawing setting, not an edit, so it stays out of history.
  const followRoads = ref(true)

  const geometry = shallowRef<Array<[number, number]>>([]) // [lng, lat]
  const elevation = shallowRef<number[]>([]) // meters, aligned to geometry
  const segments = shallowRef<RouteSegment[]>([])
  const stats = ref<RouteStats | null>(null)
  const isRouting = ref(false)
  const routeError = ref<string | null>(null)

  // A route read from a file, waiting for the builder to open it.
  const pendingImport = shallowRef<{ name: string; waypoints: RouteWaypoint[] } | null>(null)

  const past = ref<BuilderSnapshot[]>([])
  const future = ref<BuilderSnapshot[]>([])

  const canUndo = computed(() => past.value.length > 0)
  const canRedo = computed(() => future.value.length > 0)
  const hasWaypoints = computed(() => waypoints.value.length > 0)
  const canRoute = computed(() => waypoints.value.length >= 2)
  // The path already returns to its start. Out-&-back / close-loop are
  // no-ops here, so the UI disables them.
  const isClosedLoop = computed(() => routeWaypoints.isClosedLoop(waypoints.value))

  const turnarounds = computed(() => routeTurnarounds(waypoints.value))

  function snapshot(): BuilderSnapshot {
    return {
      waypoints: waypoints.value.map((w) => ({ ...w })),
      mode: mode.value,
      preferences: { ...preferences.value },
    }
  }

  function apply(s: BuilderSnapshot) {
    waypoints.value = s.waypoints.map((w) => ({ ...w }))
    mode.value = s.mode
    preferences.value = { ...s.preferences }
  }

  /** Snapshot current state onto the undo stack and clear redo. Call BEFORE mutating. */
  function record() {
    past.value.push(snapshot())
    if (past.value.length > MAX_HISTORY) past.value.shift()
    future.value = []
  }

  function undo() {
    if (!canUndo.value) return
    future.value.push(snapshot())
    apply(past.value.pop()!)
  }

  function redo() {
    if (!canRedo.value) return
    past.value.push(snapshot())
    apply(future.value.pop()!)
  }

  function addWaypoint(wp: RouteWaypoint) {
    record()
    const pathMode = followRoads.value || !waypoints.value.length ? undefined : 'straight'
    waypoints.value.push(routeWaypoints.withPathMode(wp, pathMode))
  }

  /** Add a via-point at `index`, splitting the leg that ran through there. */
  function insertWaypoint(index: number, wp: RouteWaypoint) {
    record()
    waypoints.value = routeWaypoints.insertWaypoint(waypoints.value, index, wp)
  }

  function moveWaypoint(index: number, wp: RouteWaypoint) {
    if (index < 0 || index >= waypoints.value.length) return
    const last = waypoints.value.length - 1
    // On a closed loop the first and last waypoints are the same anchor.
    // Dragging either endpoint must move both so the loop stays closed.
    const wasLoop = isClosedLoop.value
    record()
    const moved = (i: number) => routeWaypoints.withPathMode(wp, waypoints.value[i].pathMode)
    waypoints.value[index] = moved(index)
    if (wasLoop && (index === 0 || index === last)) {
      const other = index === 0 ? last : 0
      waypoints.value[other] = moved(other)
    }
  }

  function removeWaypoint(index: number) {
    if (index < 0 || index >= waypoints.value.length) return
    record()
    waypoints.value = routeWaypoints.removeWaypoint(waypoints.value, index)
  }

  /** Draw the leg arriving at `index` along roads or as a straight line. */
  function setLegPathMode(index: number, pathMode: RoutePathMode) {
    const wp = waypoints.value[index]
    if (index < 1 || !wp || (wp.pathMode ?? 'snap') === pathMode) return
    record()
    waypoints.value[index] = routeWaypoints.withPathMode(wp, pathMode)
  }

  function startLoopAt(index: number) {
    if (!isClosedLoop.value || index <= 0 || index >= waypoints.value.length - 1) return
    record()
    waypoints.value = routeWaypoints.startLoopAt(waypoints.value, index)
  }

  function setPreferences(patch: RoutePreferences) {
    const next = { ...preferences.value, ...patch }
    if (JSON.stringify(next) === JSON.stringify(preferences.value)) return
    record()
    preferences.value = next
  }

  function removeLastWaypoint() {
    if (waypoints.value.length === 0) return
    record()
    waypoints.value.pop()
  }

  function clearWaypoints() {
    if (waypoints.value.length === 0) return
    record()
    waypoints.value = []
  }

  function setMode(m: RouteMode) {
    if (m === mode.value) return
    record()
    mode.value = m
  }

  /** Reverse the order of waypoints (start ↔ end). */
  function reverse() {
    if (waypoints.value.length < 2) return
    record()
    waypoints.value = routeWaypoints.reverseWaypoints(waypoints.value)
  }

  /** Append a mirror of the path back to the start (A→B becomes A→B→A). */
  function outAndBack() {
    if (waypoints.value.length < 2) return
    record()
    waypoints.value = routeWaypoints.outAndBack(waypoints.value)
  }

  /** Close the loop by returning to the first waypoint. */
  function closeLoop() {
    if (waypoints.value.length < 2) return
    const first = waypoints.value[0]
    const last = waypoints.value[waypoints.value.length - 1]
    if (first.lat === last.lat && first.lng === last.lng) return
    record()
    const pathMode = followRoads.value ? undefined : 'straight'
    waypoints.value = [...waypoints.value, routeWaypoints.withPathMode(first, pathMode)]
  }

  function setRouted(payload: {
    geometry: Array<[number, number]>
    elevation?: number[]
    segments: RouteSegment[]
    stats: RouteStats
  }) {
    geometry.value = payload.geometry
    elevation.value = payload.elevation ?? []
    segments.value = payload.segments
    stats.value = payload.stats
  }

  function clearRouted() {
    geometry.value = []
    elevation.value = []
    segments.value = []
    stats.value = null
  }

  function reset() {
    isActive.value = false
    editingRouteId.value = null
    readOnly.value = false
    scheme.value = 'server-key'
    mode.value = 'walking'
    waypoints.value = []
    preferences.value = {}
    followRoads.value = true
    clearRouted()
    past.value = []
    future.value = []
    isRouting.value = false
    routeError.value = null
  }

  /** Begin a fresh build session. */
  function start() {
    reset()
    isActive.value = true
  }

  function load(payload: LoadedRoute) {
    reset()
    isActive.value = true
    mode.value = payload.mode
    scheme.value = payload.scheme
    preferences.value = { ...payload.preferences }
    const legacyStraight = payload.pathMode === 'straight'
    waypoints.value = payload.waypoints.map((w, i) =>
      legacyStraight && i > 0 && !w.pathMode ? { ...w, pathMode: 'straight' } : { ...w },
    )
    geometry.value = payload.geometry
    elevation.value = payload.elevation ?? []
    segments.value = payload.segments ?? []
    stats.value = payload.stats ?? null
  }

  /** Render a saved route read-only (detail view preview). */
  function preview(payload: LoadedRoute) {
    load(payload)
    readOnly.value = true
  }

  /** Begin editing an existing saved route, or a new one imported from a file. */
  function startEditing(payload: LoadedRoute & { routeId: string | null }) {
    load(payload)
    editingRouteId.value = payload.routeId
  }

  return {
    // session
    isActive,
    editingRouteId,
    readOnly,
    scheme,
    // intent
    mode,
    waypoints,
    preferences,
    followRoads,
    pendingImport,
    // derived
    geometry,
    elevation,
    segments,
    stats,
    isRouting,
    routeError,
    // history
    canUndo,
    canRedo,
    hasWaypoints,
    canRoute,
    isClosedLoop,
    turnarounds,
    undo,
    redo,
    // mutations
    addWaypoint,
    insertWaypoint,
    moveWaypoint,
    removeWaypoint,
    setLegPathMode,
    startLoopAt,
    setPreferences,
    removeLastWaypoint,
    clearWaypoints,
    setMode,
    reverse,
    outAndBack,
    closeLoop,
    // derived setters
    setRouted,
    clearRouted,
    reset,
    start,
    startEditing,
    preview,
  }
})
