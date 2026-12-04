/** Keeps the style's indoor state in step with the venues in view and the floor picked. */
import {
  gatePlate,
  securityHatch,
  INDOOR_GATE_PLATE,
  INDOOR_HATCH_PREFIX,
  EXTERIOR_LEVEL,
  INDOOR_MINZOOM,
  INDOOR_SOURCE,
  INDOOR_STATE,
  INDOOR_VENUE_TILES,
  INDOOR_MAP_TILES,
} from '@/lib/map-style/indoor-layers'
import { BUILDING_3D_TILES } from '@/lib/map-style/detail-layers'
import type { FlavorId } from '@/lib/map-style/tokens'
import { addImageDrawer } from '@/lib/map/images/missing-images'
import { clearedBuildings, focusedVenue, replacedFixtures, replacedPlaces, shownInside, unitedIds, venueLevel, type FloorRequest, type IndoorFocus } from '@/lib/indoor/indoor-venue'
import { INDOOR_FIXTURES_STATE } from '@/lib/map-style/fixture-layers'
import { followPaced, onViewSettled } from '@/lib/map/camera/view-settled'

export function attachIndoor(
  map: any,
  on: {
    focus: (focus: IndoorFocus) => void
    buildings: (refs: string[]) => void
    /** Whether a click on the map is free to open a venue, rather than wanted by a tool. */
    clickable: () => boolean
    /** Called when a click opened a venue, so nothing else answers it. */
    claimClick: () => void
  },
) {
  let enabled = true
  let queued = 0
  let focus: IndoorFocus = null
  let buildings = ''
  let venues: any[] = []
  let places: any[] = []
  /** The floor last picked in each venue, or null for its outside, so panning away and back keeps it. */
  const picked = new Map<number, number | null>()
  let request: FloorRequest | null = null
  let pickedSinceRequest = false

  /** The focus the replaced ids were gathered under; they only grow while it holds, as each change reloads the basemap. */
  let gathered: string | null = null

  function setState(key: string, value: unknown) {
    if (map.getGlobalState?.()[key] !== value) map.setGlobalStateProperty(key, value)
  }

  function apply(next: IndoorFocus, scope = `${next?.venue.id ?? 0}:${next?.level}`) {
    const growing = scope === gathered
    gathered = scope
    const grown = (key: string, ids: string) => (growing ? unitedIds(String(map.getGlobalState?.()[key] ?? ''), ids) : ids)
    const nextBuildings = growing ? unitedIds(buildings, clearedBuildings(venues, next)) : clearedBuildings(venues, next)
    if (nextBuildings !== buildings) {
      buildings = nextBuildings
      on.buildings(buildings.split(';').filter(Boolean))
    }
    setState(INDOOR_STATE.venue, next?.venue.id ?? 0)
    setState(INDOOR_STATE.level, next ? next.level ?? EXTERIOR_LEVEL : 0)
    setState(INDOOR_STATE.places, grown(INDOOR_STATE.places, replacedPlaces(places, shownInside(next))))
    setState(INDOOR_FIXTURES_STATE, grown(INDOOR_FIXTURES_STATE, replacedFixtures(places, shownInside(next))))
    const changed = next?.venue.id !== focus?.venue.id || next?.level !== focus?.level
    focus = next
    if (changed) on.focus(focus)
  }

  function update() {
    queued = 0
    if (!map.getSource(INDOOR_SOURCE)) return
    // A change of focus lays out the indoor and basemap tiles again: once the camera rests, never mid-gesture.
    if (map.isMoving?.()) return
    if (!enabled || map.getZoom() < INDOOR_MINZOOM) {
      venues = []
      places = []
      return apply(null, 'off')
    }
    venues = map.querySourceFeatures(INDOOR_SOURCE, { sourceLayer: INDOOR_VENUE_TILES })
    places = map.querySourceFeatures(INDOOR_SOURCE, { sourceLayer: INDOOR_MAP_TILES, filter: ['==', ['get', 'kind'], 'poi'] })
    const { lng, lat } = map.getCenter()
    const venue = focusedVenue(venues, [lng, lat], focusArea())
    if (!venue) return apply(null)
    const level = venueLevel(venue, picked, request, pickedSinceRequest)
    if (level === request?.level) picked.set(venue.id, level)
    apply({ venue, level })
  }

  /** The middle half of the screen, as a ring on the ground. */
  function focusArea() {
    const { clientWidth: w, clientHeight: h } = map.getCanvas()
    return [[0.25, 0.25], [0.75, 0.25], [0.75, 0.75], [0.25, 0.75], [0.25, 0.25]]
      .map(([x, y]) => map.unproject([x * w, y * h]))
      .map(({ lng, lat }: { lng: number; lat: number }) => [lng, lat])
  }

  /** The venue whose building a click landed on, from every venue in loaded tiles. */
  function venueAt(point: { x: number; y: number }) {
    const hits = map.queryRenderedFeatures(point)
    if (hits.some((f: any) => f.layer.type === 'symbol')) return null
    const building = hits.find((f: any) => f.layer['source-layer'] === BUILDING_3D_TILES)?.properties?.id
    if (!building) return null
    const all = map.querySourceFeatures(INDOOR_SOURCE, { sourceLayer: INDOOR_VENUE_TILES })
    const feature = all.find((f: any) => String(f.properties?.buildings ?? '').split(';').includes(building))
    return feature ? Number(feature.properties.venue) : null
  }

  // Clicking a building shown from outside takes you in: below plan zoom, by flying there.
  const onClick = (e: any) => {
    if (!enabled || !on.clickable()) return
    const below = map.getZoom() < INDOOR_MINZOOM
    if (!below && focus?.level !== null) return
    const venue = venueAt(e.point)
    if (venue === null || (!below && venue !== focus?.venue.id)) return
    on.claimClick()
    if (picked.get(venue) === null) picked.delete(venue)
    if (below) map.easeTo({ center: e.lngLat, zoom: INDOOR_MINZOOM + 1.5 })
    else update()
  }

  const schedule = () => {
    if (!queued) queued = window.setTimeout(update, 120)
  }
  const tilesChanged = followPaced(map, schedule)
  const onSourceData = (e: any) => {
    if (e.sourceId === INDOOR_SOURCE && e.tile) tilesChanged()
  }
  const onStyleLoad = () => {
    focus = null
    buildings = ''
    gathered = null
    schedule()
  }

  const drawImage = (id: string) => {
    const ratio = window.devicePixelRatio || 1
    const drawn = id === INDOOR_GATE_PLATE ? gatePlate(ratio)
      : id.startsWith(INDOOR_HATCH_PREFIX) ? securityHatch(id.slice(INDOOR_HATCH_PREFIX.length) as FlavorId, ratio)
      : null
    if (drawn) map.addImage(id, drawn.image, drawn.options)
  }

  map.on('sourcedata', onSourceData)
  map.on('style.load', onStyleLoad)
  const stopSettled = onViewSettled(map, schedule)
  const removeImageDrawer = addImageDrawer(map, drawImage)
  map.on('click', onClick)

  return {
    setEnabled(value: boolean) {
      enabled = value
      update()
    },
    /** A level to show, or null for the venue's outside. */
    setLevel(level: number | null) {
      if (!focus) return
      picked.set(focus.venue.id, level)
      pickedSinceRequest = true
      apply({ venue: focus.venue, level })
    },
    /** Shows a guided step's floor, now and whenever its venue comes into view, until the rider picks another. */
    requestLevel(next: FloorRequest | null) {
      if (next?.key === request?.key) return
      request = next
      pickedSinceRequest = false
      if (!focus) return
      const level = venueLevel(focus.venue, picked, request, false)
      if (level === focus.level) return
      picked.set(focus.venue.id, level)
      apply({ venue: focus.venue, level })
    },
    detach() {
      map.off('sourcedata', onSourceData)
      map.off('style.load', onStyleLoad)
      stopSettled()
      removeImageDrawer()
      map.off('click', onClick)
      if (queued) clearTimeout(queued)
    },
  }
}
