/** Tells the style which basemap places a campus label has taken over, as campus tiles load. */
import { CAMPUS_TILES, DETAIL_SOURCE } from '@/lib/map-style/detail-layers'
import { CAMPUS_STATE, campusTakeovers } from '@/lib/map-style/campus-labels'

export function attachCampusLabels(map: any) {
  let known: Record<string, number> = {}
  let queued = 0

  function update() {
    queued = 0
    if (!map.getSource(DETAIL_SOURCE)) return
    // Setting the state lays the POI tiles out again: once the camera rests, never mid-gesture.
    if (map.isMoving?.()) return
    const found = campusTakeovers(map.querySourceFeatures(DETAIL_SOURCE, { sourceLayer: CAMPUS_TILES }))
    if (Object.keys(found).every(id => known[id] === found[id])) return
    known = { ...known, ...found }
    map.setGlobalStateProperty(CAMPUS_STATE, known)
  }

  const schedule = () => {
    if (!queued) queued = window.setTimeout(update, 150)
  }
  const onSourceData = (e: any) => {
    if (e.sourceId === DETAIL_SOURCE && e.tile) schedule()
  }
  const onStyleLoad = () => {
    known = {}
    schedule()
  }

  map.on('sourcedata', onSourceData)
  map.on('style.load', onStyleLoad)
  map.on('moveend', schedule)

  return {
    detach() {
      map.off('sourcedata', onSourceData)
      map.off('style.load', onStyleLoad)
      map.off('moveend', schedule)
      if (queued) clearTimeout(queued)
    },
  }
}
