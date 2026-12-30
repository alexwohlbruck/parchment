import mitt from 'mitt'
import { computed, ref, shallowRef } from 'vue'
import { defineStore } from 'pinia'
import {
  Basemap,
  MapEngine,
  MapSettings,
  MapEvents,
  MapCamera,
  MapTheme,
  MapStyleId,
  PoiStyleId,
  Pegman,
  MapProjection,
  MapControlSettings,
  ControlVisibility,
  LocateFlySpeed,
  StartupLocation,
  GridSnapMode,
  PointerGestures,
  ShadowMode,
  MAP_STYLE_IDS,
} from '@/types/map.types'
import { MapStrategy } from '@/services/map/strategies/map-strategy'
import { useStorage } from '@vueuse/core'
import type { IndoorFocus } from '@/lib/indoor/indoor-venue'
import { resolveHdRoads } from '@/lib/map-style/hd-roads'
import { DEFAULT_IMAGERY_STACK } from '@server/constants/default-imagery'

const emitter = mitt<MapEvents>()

const defaultSettings: MapSettings = {
  theme: MapTheme.LIGHT,
  engine: MapEngine.RESSEL,
  projection: MapProjection.GLOBE,
  basemap: 'standard',
  mapStyle: 'charlotte',
  poiStyle: 'badge',
  terrain3d: true,
  buildings3d: true,
  objects3d: true,
  shadows: ShadowMode.ALWAYS,
  plantDay: null,
  seasons: true,
  hillshade: true,
  sunByTime: true,
  poiLabels: true,
  roadLabels: true,
  transitLabels: true,
  placeLabels: true,
  hdRoads: null,
  indoorMaps: true,
  northUpSnap: true,
  gridSnapMode: GridSnapMode.NORTH_UP,
  pointerGestures: PointerGestures.NATURAL,
  locateFlySpeed: LocateFlySpeed.NORMAL,
  startupLocation: StartupLocation.LAST_VISITED,
  satelliteImagery: [...DEFAULT_IMAGERY_STACK],
}

// Compute default control settings based on screen size (mobile vs desktop)
// This only runs on first load when no saved settings exist
function getDefaultControlSettings(): MapControlSettings {
  const isMobile = typeof window !== 'undefined' && window.innerWidth < 768 // md breakpoint

  return {
    zoom: isMobile ? ControlVisibility.NEVER : ControlVisibility.ALWAYS,
    compass: isMobile
      ? ControlVisibility.WHILE_ROTATING
      : ControlVisibility.ALWAYS,
    scale: isMobile
      ? ControlVisibility.WHILE_ZOOMING
      : ControlVisibility.ALWAYS,
    streetView: isMobile
      ? ControlVisibility.WHILE_ACTIVE
      : ControlVisibility.ALWAYS,
    locate: ControlVisibility.ALWAYS,
    weather: ControlVisibility.ALWAYS,
    camera: ControlVisibility.NEVER,
  }
}

export const useMapStore = defineStore('map', () => {
  let mapStrategy: MapStrategy

  function setMapStrategy(map: MapStrategy) {
    mapStrategy = map
  }

  /**
   * The live map strategy, or undefined before the map has loaded. Kept out
   * of reactive state deliberately — it wraps a mapbox/maplibre instance,
   * and making that a Pinia ref would have Vue walk the whole map object on
   * every change.
   */
  function getMapStrategy(): MapStrategy | undefined {
    return mapStrategy
  }

  // A missing module is a fallback for this session, not a saved engine choice.
  let temporaryMapLibre = false
  const settings = useStorage<MapSettings>('map', { ...defaultSettings }, undefined, {
    serializer: {
      read: raw => JSON.parse(raw),
      write: value => JSON.stringify(temporaryMapLibre && value.engine === MapEngine.MAPLIBRE
        ? { ...value, engine: MapEngine.RESSEL }
        : value),
    },
  })

  function useEngine(engine: MapEngine, temporary = false) {
    // Replace the object so explicitly choosing an already visible fallback is saved too.
    temporaryMapLibre = temporary
    settings.value = { ...settings.value, engine }
  }

  /**
   * The user's own appearance settings, parked while a canvas overrides them.
   *
   * Overrides are applied by writing into `settings`, so every watcher and
   * strategy call that already reacts to them keeps working — there is no
   * second path to the map. That leaves one hazard: `settings` is persisted,
   * so a tab closed mid-canvas would leave the canvas's choices looking like
   * the user's. Parking the originals here, persisted too, means the next
   * start can always hand them back.
   */
  // Empty rather than null: `useStorage` picks its serializer from the
  // default, and a null default gets the one that stringifies with `String()`
  // — an object written through it comes back as "[object Object]".
  const parkedSettings = useStorage<Partial<MapSettings>>(
    'map-parked-settings',
    {},
  )

  // Anything still parked at startup was never handed back — the tab went
  // away while a canvas had the map. Give it back now, BEFORE the migration
  // below: while a canvas holds the map, `settings` carries the canvas's
  // choices, and deriving the 3D split from those would hand the user back a
  // skyline the canvas asked for rather than the one they set.
  if (Object.keys(parkedSettings.value).length) {
    Object.assign(settings.value, parkedSettings.value)
    parkedSettings.value = {}
  }

  // One-time split of the single "3D objects" switch into buildings and scene
  // objects. `useStorage` returns the stored object as-is rather than merging
  // new defaults into it, so without this an existing install would come back
  // with `buildings3d` undefined and its skyline flat.
  if (settings.value.buildings3d === undefined) {
    settings.value.buildings3d = settings.value.objects3d ?? true
  }
  if (settings.value.objects3d === undefined) settings.value.objects3d = true
  settings.value.engine ??= defaultSettings.engine
  settings.value.shadows ??= ShadowMode.ALWAYS
  settings.value.plantDay ??= null
  settings.value.seasons ??= true
  settings.value.hillshade ??= true
  settings.value.sunByTime ??= true
  settings.value.satelliteImagery ??= [...DEFAULT_IMAGERY_STACK]
  settings.value.basemap ??= 'standard'
  // A retired style id, such as the one Charlotte had while it was called Parchment.
  if (!MAP_STYLE_IDS.includes(settings.value.mapStyle)) settings.value.mapStyle = defaultSettings.mapStyle

  // HD roads became default-on for MapLibre. A stored `false` from the old
  // default can't be told apart from a chosen one, so clear it once.
  const hdRoadsDefaultApplied = useStorage('map-hd-roads-default', false)
  if (!hdRoadsDefaultApplied.value) {
    if (settings.value.hdRoads === false) settings.value.hdRoads = null
    hdRoadsDefaultApplied.value = true
  }

  // Indoor maps became default-on once MapLibre drew them; clear the old default once.
  const indoorDefaultApplied = useStorage('map-indoor-default', false)
  if (!indoorDefaultApplied.value) {
    settings.value.indoorMaps = true
    indoorDefaultApplied.value = true
  }

  /** The user's own settings, whatever a canvas is showing over them. */
  const ownSettings = computed<MapSettings>(() => ({
    ...settings.value,
    ...parkedSettings.value,
  }))

  function setOwnSettings(patch: Partial<MapSettings>) {
    for (const key of Object.keys(patch) as Array<keyof MapSettings>) {
      const target = key in parkedSettings.value ? parkedSettings.value : settings.value
      Object.assign(target, { [key]: patch[key] })
    }
  }

  const hdRoads = computed(() =>
    resolveHdRoads(settings.value.hdRoads, settings.value.engine),
  )

  const controlSettings = useStorage<MapControlSettings>(
    'map-controls',
    getDefaultControlSettings(),
    undefined,
    { mergeDefaults: true },
  )

  // Only a compass the user picked syncs, so a device's default never overrides another's.
  const compassChosen = useStorage(
    'map-compass-chosen',
    controlSettings.value.compass !== getDefaultControlSettings().compass,
  )

  function chooseCompass(visibility: MapControlSettings['compass']) {
    controlSettings.value.compass = visibility
    compassChosen.value = true
  }

  const persistedCamera = useStorage<MapCamera>('map-camera', {
    center: [-44.808291513887866, 21.851187958608364],
    zoom: 2,
    bearing: 0,
    pitch: 0,
  })

  // Live camera, written on every `move` frame during gestures. Kept out of
  // useStorage: writing through that ref serializes to localStorage
  // synchronously, which is a per-frame main-thread cost. setMapCamera
  // (moveend) is the only writer that persists.
  const mapCamera = ref<MapCamera>(persistedCamera.value)

  const isMapReady = ref(false)
  // Interaction states the map controls show and hide on.
  const isRotatedOrPitched = ref(false)
  const isCurrentlyRotating = ref(false)
  const isCurrentlyZooming = ref(false)

  function setMapCamera(camera: MapCamera) {
    mapCamera.value = camera
    persistedCamera.value = camera
  }

  function setBasemap(basemap: Basemap) {
    settings.value.basemap = basemap
  }

  function setMapStyle(styleId: MapStyleId) {
    settings.value.mapStyle = styleId
  }

  function setPoiStyle(poiStyle: PoiStyleId) {
    settings.value.poiStyle = poiStyle
  }

  function setSatelliteImagery(ids: string[]) {
    settings.value.satelliteImagery = ids
  }

  // Event methods
  function on<K extends keyof MapEvents>(
    event: K,
    handler: (data: MapEvents[K]) => void,
  ) {
    emitter.on(event, handler)
  }

  function off<K extends keyof MapEvents>(
    event: K,
    handler: (data: MapEvents[K]) => void,
  ) {
    emitter.off(event, handler)
  }

  function emit<K extends keyof MapEvents>(event: K, data: MapEvents[K]) {
    emitter.emit(event, data)
  }

  const pegman = ref<Pegman | null>(null)

  /** The venue whose floors the picker offers, and the one showing. */
  const indoorFocus = shallowRef<IndoorFocus>(null)

  function setPegman(pegman_: Pegman) {
    pegman.value = pegman_
  }

  function clearPegman() {
    pegman.value = null
  }

  return {
    parkedSettings,

    useEngine,
    setMapStrategy,
    getMapStrategy,
    settings,
    ownSettings,
    setOwnSettings,
    hdRoads,
    controlSettings,
    compassChosen,
    chooseCompass,
    mapCamera,
    isMapReady,
    isRotatedOrPitched,
    isCurrentlyRotating,
    isCurrentlyZooming,
    setMapCamera,
    setBasemap,
    setMapStyle,
    setPoiStyle,
    setSatelliteImagery,
    on,
    off,
    emit,
    pegman,
    setPegman,
    clearPegman,
    indoorFocus,
  }
})
