import spec from '@/lib/map-style/spec.json'
import {
  GOLF_HOLE_LABEL_LAYER,
  GOLF_PIN_LAYER,
  DISC_GOLF_BASKET_LAYER,
} from '@/lib/map-style/detail-layers'
import {
  BASEMAP_AERIALWAY_LAYERS,
  PISTE_SYMBOL_LAYER,
  PISTE_LABEL_LAYER,
  LIFT_LABEL_LAYER,
} from '@/lib/map-style/ski-layers'
import { TRANSIT_POI_CLASSES } from '@/lib/map-style/transit-poi.mjs'
import { CYCLING_SUFFIX } from '@/lib/map-style/cycling.mjs'
import { CYCLING_WAYS_LAYER_IDS } from '@/lib/map-style/cycling-layers'
import { POI_DOTS_LAYER } from '@/lib/map-style/poi-dots'
import { BUILDING_LABELS_LAYER } from '@/lib/map-style/building-labels'
import { CAMPUS_LABELS_LAYER } from '@/lib/map-style/campus-labels'
import { BASEMAP_CONTINENT_LABELS, GLOBE_CONTINENT_LABELS } from '@/lib/map-style/globe-layers'

export const specLayers = (spec as { layers: any[] }).layers

/**
 * Layer groups the map strategy toggles, derived from the spec rather than
 * hand-listed, so a regenerated spec cannot silently drop one out of a toggle.
 */
function idsWhere(pred: (l: any) => boolean): string[] {
  return specLayers.filter(pred).map(l => l.id)
}

/** Every `class` value a layer's filter tests for, however deeply nested. */
function filterClasses(filter: any, found = new Set<string>()): Set<string> {
  if (!Array.isArray(filter)) return found
  const [op, subject, values] = filter
  if (op === 'match' && Array.isArray(subject) && subject[0] === 'get' && subject[1] === 'class' && Array.isArray(values)) {
    for (const v of values) found.add(v)
  }
  for (const part of filter) filterClasses(part, found)
  return found
}

/** A POI layer that draws transit stops and nothing else. */
function isTransitStopLayer(l: any): boolean {
  if (l.type !== 'symbol' || l['source-layer'] !== 'poi') return false
  const classes = filterClasses(l.filter)
  return classes.size > 0 && [...classes].every(c => TRANSIT_POI_CLASSES.includes(c))
}

export const layerGroups = {
  poi: [
    POI_DOTS_LAYER,
    BUILDING_LABELS_LAYER,
    CAMPUS_LABELS_LAYER,
    ...idsWhere(
      l => l.type === 'symbol' && ['poi', 'housenumber', 'aerodrome_label', 'mountain_peak'].includes(l['source-layer']),
    ),
  ],
  /** Hidden with the POI labels, but not clickable: a hole, pin or run is not a place the sheet can open. */
  detailLabels: [GOLF_HOLE_LABEL_LAYER, GOLF_PIN_LAYER, DISC_GOLF_BASKET_LAYER, PISTE_SYMBOL_LAYER, PISTE_LABEL_LAYER],
  roadLabels: [
    ...idsWhere(l => l.type === 'symbol' && l['source-layer'] === 'transportation_name' && !BASEMAP_AERIALWAY_LAYERS.includes(l.id)),
    LIFT_LABEL_LAYER,
  ],
  /**
   * Transit stop labels, not the rails under them. The transit overlay redraws
   * these stops itself, so the basemap's copies hide while it is on — but the
   * railway network is basemap cartography and stays either way. Matching on
   * layer *id* instead caught only the `Railway` / `rail` line layers, so
   * turning transit on erased the rails and left every stop label doubled.
   */
  transit: idsWhere(isTransitStopLayer),
  placeLabels: idsWhere(l => l.type === 'symbol' && l['source-layer'] === 'place')
    .map(id => (id === BASEMAP_CONTINENT_LABELS ? GLOBE_CONTINENT_LABELS : id)),
  /**
   * The green twins of the road layers; see `addCyclingSurface` in
   * `convert-basemap-style.mjs`. They ship hidden, so nothing switches them on
   * but the cycling layer group.
   */
  /**
   * Everything green: the twins the spec carries for ways our own tiles know
   * are cycling infrastructure, and the tint drawn from Barrelman for the
   * on-street network they cannot see. One toggle, because to a rider they are
   * one network.
   */
  cycling: [
    ...idsWhere(l => l.id.endsWith(CYCLING_SUFFIX)),
    ...CYCLING_WAYS_LAYER_IDS,
  ],
  building3d: specLayers.find(l => l.type === 'fill-extrusion')?.id ?? 'Building 3D',
}

/** The label toggles, each by the group name the strategy hides its layers under. */
export const labelGroups = {
  poi: [...layerGroups.poi, ...layerGroups.detailLabels],
  roadLabels: layerGroups.roadLabels,
  transit: layerGroups.transit,
  placeLabels: layerGroups.placeLabels,
}

/** The layers a library group's `basemapGroup` switches with it, or undefined for an unknown name. */
export function basemapGroup(name: string): string[] | undefined {
  const ids = (layerGroups as Record<string, string | string[]>)[name]
  return Array.isArray(ids) ? ids : undefined
}
