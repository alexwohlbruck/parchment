import { computed, onScopeDispose, ref, watch } from 'vue'
import type { Map as MaplibreMap, MapLibreEvent } from 'maplibre-gl'
import { LngLat } from 'maplibre-gl'
import { useMapStore } from '@/stores/map/map.store'
import { useMapService } from '@/services/map/map.service'
import { PLACE_POINT_ZOOM } from '@/lib/place/place-camera'
import { useAppStore } from '@/stores/app.store'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { guidanceEngine } from '@/services/guidance/guidance-engine.service'
import { register as registerTick, type Tick } from '@/lib/map/motion/animation-scheduler'
import { beyondMapPadding, calculateFitPadding, toContainerRect } from '@/lib/map/camera/map-padding'
import { createSpring, stepAngleSpring, stepSpring } from '@/lib/guidance/spring'
import { deckLiftAt } from '@/services/guidance/deck-lift.service'
import { sampleFacing } from '@/services/guidance/facing.service'
import { holdBearing } from '@/lib/guidance/facing'
import { CAMERA_MODES, frameCamera, framingSpeed, metersPerPixel } from '@/lib/guidance/camera-framing'
import { createFramingSpeed, holdZoom, stepFramingSpeed } from '@/lib/guidance/framing-speed'
import { segmentAt } from '@/lib/guidance/nav-route'
import { trackHeldPointers } from '@/lib/map/camera/held-pointers'
import { isUserGesture, stateAfterGesture, type CameraState } from '@/lib/guidance/camera-gesture'
import { navCameraMode } from '@/lib/guidance/power-budget'
import { frameIntervalFor, CRUISE_SECONDS, FOLLOW_PLACEMENT_MS } from '@/lib/guidance/frame-pacing'
import { FOLLOW_FRAME } from '@/lib/map/camera/view-settled'
import { projectLatLng } from '@/lib/geo/geodesy'

const ZOOM_SMOOTH_SEC = 1.2
const PITCH_SMOOTH_SEC = 1
const LIFT_SMOOTH_SEC = 0.5
/** Below this the centre stays clamped to the ground. */
const LIFT_MIN_METERS = 0.5
const BEARING_SMOOTH_SEC = 0.5
const AUTO_RESUME_MS = 10_000
/** Springs step at most this far, s, so a long gap between frames doesn't jump the camera. */
const MAX_STEP_SEC = 0.5
const PACE_GRACE_MS = 20
const FOCAL_GAIN = 0.5
const OVERVIEW_DURATION_MS = 800
const USER_MOVE_START = ['dragstart', 'zoomstart', 'rotatestart', 'pitchstart'] as const
const USER_MOVE_END = ['dragend', 'zoomend', 'rotateend', 'pitchend'] as const

type GestureEvent = MapLibreEvent & { originalEvent?: Event }

export function useGuidanceCamera() {
  const guidance = useGuidanceStore()
  const appStore = useAppStore()
  const strategy = useMapStore().getMapStrategy()
  const map = strategy?.mapInstance as MaplibreMap | undefined
  const state = ref<CameraState>('following')
  const mapService = useMapService()
  const entryView = { pitch: map?.getPitch() ?? 0, bearing: map?.getBearing() ?? 0 }

  const zoom = createSpring(map?.getZoom() ?? 15)
  const pitch = createSpring(map?.getPitch() ?? 0)
  const bearing = createSpring(map?.getBearing() ?? 0)
  const lift = createSpring(0)
  let focalOffset = 0
  const speedBands = createFramingSpeed()
  let heldZoom: number | null = null
  let heldFacing: number | null = null
  let lastMs = performance.now()
  let resumeTimer: ReturnType<typeof setTimeout> | null = null
  const heldPointers = trackHeldPointers(() => map?.getCanvasContainer())

  function clearResumeTimer() {
    if (resumeTimer) clearTimeout(resumeTimer)
    resumeTimer = null
  }

  function visibleRect() {
    if (!map) return null
    const container = map.getContainer().getBoundingClientRect()
    return toContainerRect(appStore.visibleMapArea, container)
  }

  function visibleAbove(visible: ReturnType<typeof visibleRect>, above?: number) {
    if (!visible || above == null || !map) return visible
    const bottom = above - map.getContainer().getBoundingClientRect().top
    return { ...visible, height: Math.max(0, Math.min(visible.y + visible.height, bottom) - visible.y) }
  }

  function unpace() {
    strategy?.paceFrames(0)
    strategy?.paceLabels(null)
  }

  const tick: Tick = nowMs => {
    // Each jump resets MapLibre's gesture handlers, so a held pointer pauses it or a drag could never start.
    if (!map || state.value !== 'following' || heldPointers.count > 0) {
      lastMs = nowMs
      return map && state.value === 'following' ? 'active' : 'idle'
    }
    if (!guidanceEngine.frameDue(nowMs)) return guidanceEngine.untilFrame(nowMs)
    const dt = Math.min(MAX_STEP_SEC, Math.max(0, (nowMs - lastMs) / 1000))
    lastMs = nowMs
    const route = guidanceEngine.route
    const puck = guidanceEngine.sample()
    const visible = visibleRect()
    if (!route || !puck || !visible) return 'active'

    const travelMode = segmentAt(route, puck.s)?.mode ?? 'driving'
    const facing = sampleFacing()
    heldFacing = facing?.compass != null ? holdBearing(heldFacing, facing.compass) : null
    const target = frameCamera({
      route,
      puck,
      mode: guidance.cameraMode,
      bearingMode: guidance.preferences.bearingMode,
      travelMode,
      visibleHeight: visible.height,
      speed: stepFramingSpeed(speedBands, framingSpeed(route, puck, travelMode), nowMs / 1000),
      tuning: guidance.cameraTuning,
      facing: facing && heldFacing != null && facing.weight > 0 ? { bearing: heldFacing, weight: facing.weight } : undefined,
    })
    heldZoom = holdZoom(heldZoom, target.zoom, target.framingManeuver)

    stepSpring(zoom, heldZoom, ZOOM_SMOOTH_SEC, dt)
    stepSpring(pitch, target.pitch, PITCH_SMOOTH_SEC, dt)
    stepAngleSpring(bearing, target.bearing, BEARING_SMOOTH_SEC, dt)

    const center = focalOffset > 0
      ? projectLatLng(puck.position, focalOffset, bearing.value, 1)
      : puck.position
    map.jumpTo({
      center: [center.lng, center.lat],
      zoom: zoom.value,
      pitch: pitch.value,
      bearing: bearing.value,
    }, FOLLOW_FRAME)
    stepSpring(lift, deckLiftAt(puck.s), LIFT_SMOOTH_SEC, dt)
    strategy?.liftCenter(lift.value > LIFT_MIN_METERS ? lift.value : 0)

    // Nudge the centre along the heading until the puck lands on the focal line.
    const desiredY = visible.y + target.focal * visible.height
    const error = map.project([puck.position.lng, puck.position.lat]).y - desiredY
    const groundPerPixel =
      metersPerPixel(zoom.value, puck.position.lat) / Math.max(0.35, Math.cos((pitch.value * Math.PI) / 180))
    // Ressel has no pixel for a puck that is off screen or while it starts.
    if (Number.isFinite(error)) focalOffset = Math.max(0, Math.min(3000, focalOffset - error * groundPerPixel * FOCAL_GAIN))

    const motion = {
      speed: puck.speed,
      zoom: zoom.value,
      lat: puck.position.lat,
      pitch: pitch.value,
      zoomVelocity: zoom.velocity,
      bearingVelocity: bearing.velocity,
      pitchVelocity: pitch.velocity,
    }
    const interval = frameIntervalFor(motion, guidance.powerBudget.frameStepPx, target.secondsToManeuver > CRUISE_SECONDS)
    guidanceEngine.setFrameInterval(interval)
    // The map's own follow-up redraws keep the camera's pace, a frame's grace short of it so they never hold a camera frame back.
    strategy?.paceFrames(Math.max(0, interval - PACE_GRACE_MS))
    strategy?.paceLabels(FOLLOW_PLACEMENT_MS)
    return 'active'
  }

  function syncSpringsToMap() {
    if (!map) return
    zoom.value = map.getZoom()
    pitch.value = map.getPitch()
    bearing.value = map.getBearing()
    zoom.velocity = pitch.velocity = bearing.velocity = 0
  }

  function follow() {
    clearResumeTimer()
    heldZoom = null
    syncSpringsToMap()
    lastMs = performance.now()
    state.value = 'following'
  }

  /**
   * Frames the route still ahead, and `alongside` it, such as places a panel offers.
   * `above` is a viewport y the framing stays over, for an open sheet the map isn't told about.
   */
  function overview(alongside: { lat: number; lng: number }[] = [], above?: number) {
    const route = guidanceEngine.route
    const puck = guidanceEngine.sample()
    const visible = visibleAbove(visibleRect(), above)
    if (!map || !route || !visible) return
    clearResumeTimer()
    state.value = 'overview'
    guidanceEngine.setFrameInterval(0)
    const from = puck?.s ?? 0
    const points = route.points.filter((_, i) => route.cumulative[i] >= from)
    if (puck) points.unshift(puck.position)
    points.push(...alongside)
    if (points.length < 2) return
    const lngs = points.map(p => p.lng)
    const lats = points.map(p => p.lat)
    const container = map.getContainer()
    map.fitBounds(
      [[Math.min(...lngs), Math.min(...lats)], [Math.max(...lngs), Math.max(...lats)]],
      {
        padding: beyondMapPadding(calculateFitPadding(visible, container.clientWidth, container.clientHeight, above != null), map.getPadding()),
        bearing: 0,
        pitch: 0,
        duration: OVERVIEW_DURATION_MS,
      },
    )
  }

  /** Stops following and settles on the destination as its page frames it, at the tilt and heading navigation began with. */
  function arrive(destination: { lat: number; lng: number }) {
    clearResumeTimer()
    state.value = 'free'
    guidanceEngine.setFrameInterval(0)
    strategy?.liftCenter(0)
    mapService.flyTo({ center: new LngLat(destination.lng, destination.lat), zoom: PLACE_POINT_ZOOM, ...entryView })
  }

  /** The camera button: resumes following when free, otherwise cycles the mode. */
  function pressCameraButton() {
    if (state.value !== 'following') return follow()
    const modes = CAMERA_MODES.filter(mode => navCameraMode(mode, guidance.powerBudget) === mode)
    const next = modes[(modes.indexOf(guidance.cameraMode) + 1) % modes.length]
    guidance.preferences.cameraMode = next
  }

  const onUserMoveStart = (event: GestureEvent) => {
    if (!isUserGesture(event)) return
    unpace()
    clearResumeTimer()
    state.value = stateAfterGesture(state.value)
  }
  const onUserMoveEnd = (event: GestureEvent) => {
    if (!isUserGesture(event) || state.value !== 'free') return
    clearResumeTimer()
    resumeTimer = setTimeout(follow, AUTO_RESUME_MS)
  }

  const stopFloor = watch(() => guidance.powerBudget.minFrameMs, ms => guidanceEngine.setFrameFloor(ms), { immediate: true })
  const stopPace = watch(state, next => next !== 'following' && unpace())

  let unregister: (() => void) | null = null
  if (map) {
    for (const type of USER_MOVE_START) map.on(type, onUserMoveStart)
    for (const type of USER_MOVE_END) map.on(type, onUserMoveEnd)
    unregister = registerTick(tick)
  }

  onScopeDispose(() => {
    unregister?.()
    stopFloor()
    stopPace()
    unpace()
    clearResumeTimer()
    guidanceEngine.setFrameInterval(0)
    guidanceEngine.setFrameFloor(0)
    if (map) {
      for (const type of USER_MOVE_START) map.off(type, onUserMoveStart)
      for (const type of USER_MOVE_END) map.off(type, onUserMoveEnd)
    }
    heldPointers.dispose()
  })

  return {
    state,
    following: computed(() => state.value === 'following'),
    follow,
    overview,
    arrive,
    pressCameraButton,
  }
}
