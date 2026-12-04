/** Tells the style which basemap places a campus label has taken over, as campus tiles load. */
import { CAMPUS_TILES, DETAIL_SOURCE } from '@/lib/map-style/detail-layers'
import { CAMPUS_STATE, campusTakeovers, firstVisibleZoom } from '@/lib/map-style/campus-labels'
import { BASEMAP_POI_LAYER, SOURCE as BASEMAP_SOURCE } from '@/lib/map-style/build'
import { followPaced, isFollowing, onViewSettled } from '@/lib/map/camera/view-settled'

type Feature = { id?: string | number; properties?: Record<string, unknown> }

export function attachCampusLabels(map: any) {
  let known: Record<string, number> = {}
  const appears: Record<string, number> = {}
  let queued = 0

  /** The zoom each campus's basemap place first draws at, for places whose tiles are in. */
  function learnAppearances(campuses: Feature[]) {
    const pending = new Set(campuses.map(f => String(f.id)).filter(id => !(id in appears)))
    if (!pending.size || !map.getLayer(BASEMAP_POI_LAYER) || !map.getSource(BASEMAP_SOURCE)) return
    const opacities = ['icon-opacity', 'text-opacity'].map(p => map.getPaintProperty(BASEMAP_POI_LAYER, p))
    const labelZoom = Object.fromEntries(campuses.map(f => [String(f.id), Number(f.properties?.label_zoom)]))
    for (const place of map.querySourceFeatures(BASEMAP_SOURCE, { sourceLayer: 'poi' }) as Feature[]) {
      const id = String(place.id)
      if (!pending.has(id)) continue
      pending.delete(id)
      appears[id] = firstVisibleZoom(opacities, place, 0, labelZoom[id]) ?? labelZoom[id]
    }
  }

  function update() {
    queued = 0
    if (!map.getSource(DETAIL_SOURCE)) return
    // Setting the state lays the POI tiles out again: once the camera rests, never mid-gesture.
    if (map.isMoving?.()) return
    const campuses = map.querySourceFeatures(DETAIL_SOURCE, { sourceLayer: CAMPUS_TILES }) as Feature[]
    learnAppearances(campuses)
    const found = campusTakeovers(campuses, appears)
    if (Object.keys(found).every(id => known[id] === found[id])) return
    known = { ...known, ...found }
    map.setGlobalStateProperty(CAMPUS_STATE, known)
  }

  const schedule = () => {
    if (!queued) queued = window.setTimeout(update, 150)
  }
  const tilesChanged = followPaced(map, schedule)
  const onSourceData = (e: any) => {
    if (e.tile && (e.sourceId === DETAIL_SOURCE || e.sourceId === BASEMAP_SOURCE)) tilesChanged()
  }
  const onStyleLoad = () => {
    known = {}
    for (const id in appears) delete appears[id]
    schedule()
  }

  map.on('sourcedata', onSourceData)
  map.on('style.load', onStyleLoad)
  // Following, only a new tile can change the answer, and those arrive through `tilesChanged`.
  const stopSettled = onViewSettled(map, () => isFollowing(map) || schedule())

  return {
    detach() {
      map.off('sourcedata', onSourceData)
      map.off('style.load', onStyleLoad)
      stopSettled()
      if (queued) clearTimeout(queued)
    },
  }
}
