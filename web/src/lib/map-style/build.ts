import type { LayerSpecification, StyleSpecification } from 'maplibre-gl'
import { imageryStyle, type ImagerySource } from '@/lib/imagery/imagery-stack'
import type { MapStyleId, PoiStyleId } from '@/types/map.types'
import { MapProjection } from '@/types/map.types'
import { hidingReplaced } from '@/lib/map-objects/landmarks/landmarks'
import { withEntrance } from './layer-entrance'
import spec from './spec.json'
import {
  detailSources,
  parkingLayers,
  treeLayers,
  landmarkLayers,
  readOnlyDetailLayers,
  keepDetailLayer,
  coasterTrackLayers,
  pitchLayers,
  golfSurfaceLayers,
  golfHoleLayers,
  golfLabelLayers,
  type DetailLabelStyle,
  plantedAreaLayers,
  BUILDINGS_SOURCE,
  DETAIL_SOURCE,
  BUILDING_3D_TILES,
  PROMOTED_REFS,
  BRIDGE_DECK_TILES,
} from './detail-layers'
import { monorailLayers } from './monorail-layers'
import { combineFilters } from './combine-filters'
import {
  skiAreaLayers,
  pisteLayers,
  liftLayers,
  skiLabelLayers,
  BASEMAP_AERIALWAY_LAYERS,
} from './ski-layers'
import {
  INDOOR_SOURCE,
  indoorLabelLayers,
  indoorLayers,
  indoorSource,
  indoorUndergroundLayer,
  indoorFootprintLayer,
  indoorState,
  withoutIndoorPlaces,
} from './indoor-layers'
import { trackLayers, racewayLayer } from './track-layers'
import { fixtureLayers } from './fixture-layers'
import { stepsLayers } from './steps-layers'
import { ROAD_GLYPH_TILES, asphaltRoads, darkenRoads, roadMarkingLayers, signalLayer } from './road-markings'
import { withTypography } from './typography'
import { BELOW_LANES, aboveBridgesIndex, bridgeBandIndex } from './brunnel'
import { BUILDING_TINT } from './building-color.mjs'
import { cyclingStrokeLayers, cyclingWaysLayers } from './cycling-layers'
import { barrelmanBuildingsReady, barrelmanBuildingsTiles } from './barrelman-buildings'
import { poiDotLayer } from './poi-dots'
import { withBuildingLabels } from './building-labels'
import {
  CAMPUS_PLACE_TILES,
  campusState,
  withCampusAreas,
  withCampusLabels,
  withoutCampusPlaces,
} from './campus-labels'
import { GLOBE_NAMES, GLOBE_SOURCE, globeSources, withGlobeLayers } from './globe-layers'
import { NEIGHBOURHOOD_SOURCE, NEIGHBOURHOOD_TILES, neighbourhoodSource, withNeighbourhoodLabels } from './neighbourhood-labels'
import { ABORIGINAL_LANDS_SOURCE, ABORIGINAL_LANDS_TILES, aboriginalLandsSource, withAboriginalLands } from './aboriginal-lands'
import { buildingFacadeStyle } from './building-facade'
import {
  themeBuildingPastels,
  themeBuildingTint,
  themeEngraved,
  themeGlobe,
  themeSky,
  themeTypography,
} from './themes'
import { withChartEngraving } from './chart-engraving'
import {
  type FlavorId,
  type PlaceCategoryId,
  FALLBACK_CATEGORY_COLORS,
  tokenMap,
  resolve,
} from '@/lib/map-style/tokens'
import { specLayers } from '@/lib/map-style/layer-groups'
import { buildTileUrl, detailTileUrl, origin, vectorSource } from '@/lib/map-style/tile-urls'
import {
  BUILDING_ROOF_EDGE_LAYER,
  withRoundedRoofEdge,
  type BuildingPaint,
  paintedBuildingColor,
  withBuildingColor,
} from '@/lib/map-style/building-paint'

/**
 * Assembles the basemap style from the converted layer spec and a flavor's
 * colour tokens.
 *
 * `spec.json` holds MapTiler Streets v2's layers — same filters, ramps and
 * draw order — with every colour replaced by an `"@token"` reference.
 * `tokens.light.json` / `tokens.dark.json` hold what those tokens resolve to;
 * both come from MapTiler's own Streets and Streets Dark, so dark is real
 * cartography rather than light run through a transform. Regenerate all three
 * with `bun run build:style`.
 */


/**
 * How POIs are drawn.
 *
 * `badge` — a category-coloured disc with the glyph knocked out of it, the
 * same marker search results and saved places use.
 * `glyph` — a tinted glyph on a halo and nothing else, replicating MapTiler
 * Streets v4. Colours come from their family palette rather than Parchment's
 * categories, so it reads as their map does.
 */

export const POI_STYLES: PoiStyleId[] = ['badge', 'glyph']


export const SOURCE = 'openmaptiles'

/** The converter folds every POI family but stations into this one layer. */
export const BASEMAP_POI_LAYER = 'POI'

/**
 * How far the camera may tilt.
 *
 * Both engines default to 60, and past that MapLibre calls it experimental —
 * the far half of the view is a shallow sliver of ground, so tile counts climb
 * and label placement gets crowded. 85 is the ceiling Mapbox Standard uses and
 * the value the compass control was already written against (it clamps its own
 * drag to 85), so raising it makes the control mean what it says.
 *
 * Above roughly 70 the horizon comes into view, which is what `sky` is for.
 */
export const MAX_PITCH = 85

/**
 * The projection setting, in the two shapes MapLibre can draw.
 *
 * MapLibre projects onto a flat Mercator plane or onto a sphere, and nothing
 * else — the rest of the setting's list is Mapbox's. `globe` is not a fixed
 * sphere either: MapLibre eases it into Mercator between zoom 11 and 12, so a
 * globe map is the same flat map as a Mercator one everywhere a street is
 * legible, and the sphere is what you get on the way out.
 *
 * `ENGINE_PROJECTIONS` keeps the Mapbox-only projections out of MapLibre's
 * picker, so they should never arrive here — but a setting carried over from
 * the other engine can, and Mercator is the honest answer for those. Handing
 * MapLibre the name itself would only get a console warning and the same
 * fallback, one frame later.
 */
export function maplibreProjection(
  projection?: MapProjection,
): 'globe' | 'mercator' {
  return projection === MapProjection.GLOBE ? 'globe' : 'mercator'
}

/** Self-hosted; see `scripts/build-glyphs.mjs` and `scripts/build-sprite.mjs`. */
export const GLYPHS_PATH = '/fonts/{fontstack}/{range}.pbf'
export const SPRITE_PATH = '/sprites/parchment'


export interface BasemapStyleOptions {
  /** Base URL of the tile server (e.g. "http://localhost:5001") */
  tileServerUrl: string
  /** Theme for the basemap */
  theme: 'light' | 'dark'
  /** Which style variant to use */
  mapStyle?: MapStyleId
  /** Language code for labels (e.g. "en") */
  lang?: string
  /** Live category palette, so basemap POIs match search-result markers. */
  categoryColors?: Partial<Record<PlaceCategoryId, string>>
  /** How POIs are drawn; defaults to the category badge. */
  poiStyle?: PoiStyleId
  /** Lane-level roads at street zoom; off by default. */
  hdRoads?: boolean
  /** Ask the detail tiles for the 3D bridge decks drawn over them. */
  decks?: boolean
}

// ---------------------------------------------------------------------------
// Token resolution
// ---------------------------------------------------------------------------


type LayerOverrides = Record<
  string,
  { layout?: Record<string, unknown>; paint?: Record<string, unknown> }
>
const poiStyles = (spec as any).poiStyles as Record<'glyph', LayerOverrides>
const flavorStyles = (spec as any).flavorStyles as Record<FlavorId, LayerOverrides>


// ---------------------------------------------------------------------------
// Assembly
// ---------------------------------------------------------------------------


/**
 * Rewrite the label field to a language preference, leaving the spec's own
 * `{name:latin}` style fallbacks alone when no language is asked for.
 */
function localize(layer: any, lang?: string): any {
  if (!lang || lang === 'local' || layer.type !== 'symbol') return layer
  const field = layer.layout?.['text-field']
  if (!field) return layer
  return {
    ...layer,
    layout: {
      ...layer.layout,
      'text-field': ['coalesce', ['get', `name:${lang}`], ['get', 'name']],
    },
  }
}

/**
 * Merge a set of per-layer paint/layout overrides into the layer list.
 *
 * Both variant mechanisms in the spec — the glyph-only POI treatment and the
 * per-flavor tweaks — are keyed by layer id and hold only the properties that
 * differ, rather than a second copy of the layer. Filters and draw order stay
 * defined exactly once, in the layer list itself.
 */
function applyOverrides(
  layers: any[],
  overrides: Record<string, { layout?: Record<string, unknown>; paint?: Record<string, unknown> }>,
): any[] {
  return layers.map(l => {
    const o = overrides?.[l.id]
    if (!o) return l
    return {
      ...l,
      layout: { ...l.layout, ...o.layout },
      paint: { ...l.paint, ...o.paint },
    }
  })
}

export function buildLayers(options: {
  flavor: FlavorId
  categoryColors?: Partial<Record<PlaceCategoryId, string>>
  lang?: string
  poiStyle?: PoiStyleId
  hdRoads?: boolean
  mapStyle?: MapStyleId
}): LayerSpecification[] {
  const { flavor, categoryColors, lang, poiStyle = 'badge', hdRoads = false, mapStyle } = options
  const tokens = tokenMap(flavor, mapStyle)
  const paint: BuildingPaint = {
    tint: themeBuildingTint(mapStyle, flavor) ?? BUILDING_TINT[flavor],
    pastels: themeBuildingPastels(mapStyle, flavor),
  }
  const categories = { ...FALLBACK_CATEGORY_COLORS[flavor], ...categoryColors }

  let base = specLayers
  if (poiStyle === 'glyph') base = applyOverrides(base, poiStyles.glyph)
  base = applyOverrides(base, flavorStyles[flavor])
  base = withBuildingColor(base, flavor, paint)
  base = withRoundedRoofEdge(base)
  base = useBarrelmanBuildings(base, flavor, paint)
  base = withPoiDots(base)
  base = withBuildingLabels(base)
  base = withCampusLabels(withCampusAreas(base), BASEMAP_POI_LAYER)
  base = withGlobeLayers(base, flavor, themeGlobe(mapStyle, flavor))

  const converted = withAboriginalLands(withNeighbourhoodLabels(base
    .map(l => resolve(l, tokens, categories, flavor))
    .map(l => localize(l, lang))), flavor)

  const poi = converted.find(l => l.id === BASEMAP_POI_LAYER)
  const detailLabel: DetailLabelStyle = {
    font: poi?.layout?.['text-font'] ?? ['Geist SemiBold'],
    color: resolve('@poi_ink_park', tokens, categories, flavor),
    halo: resolve('@poi_halo', tokens, categories, flavor),
    haloWidth: poi?.paint?.['text-halo-width'] ?? 1.5,
    haloBlur: poi?.paint?.['text-halo-blur'] ?? 0,
  }

  const indoorLabels = resolve(indoorLabelLayers(flavor, detailLabel), tokens, categories, flavor)
  const fixtures = resolve(fixtureLayers(), tokens, categories, flavor)
  const layers = spliceIndoorLayers(spliceDetailLayers(darkenRoads(converted, flavor, mapStyle), flavor, hdRoads, detailLabel, mapStyle), flavor, indoorLabels, fixtures)
  const engraved = themeEngraved(mapStyle) ? withChartEngraving(layers, flavor) : layers
  return (withTypography(engraved, themeTypography(mapStyle)) as LayerSpecification[]).map(withEntrance)
}

/** Basemap layers whose places a floor plan may draw itself, on their own level. */
const INDOOR_PLACE_TILES = ['poi', 'aeroway']

/** Floor plans before the buildings, so faded towers show a basement through them; labels on top, placed first. */
function spliceIndoorLayers(layers: any[], flavor: FlavorId, labels: any[], fixtures: any[]): any[] {
  const out = layers.map(l => {
    if (l.type !== 'symbol' || l.source !== SOURCE) return l
    const indoor = INDOOR_PLACE_TILES.includes(l['source-layer']) ? { ...l, filter: withoutIndoorPlaces(l.filter) } : l
    return CAMPUS_PLACE_TILES.includes(l['source-layer']) ? { ...indoor, filter: withoutCampusPlaces(indoor.filter) } : indoor
  })
  const isBuilding = (l: any) => l['source-layer'] === 'building' || l['source-layer'] === BUILDING_3D_TILES
  const firstBuilding = out.findIndex(isBuilding)
  out.splice(firstBuilding < 0 ? out.length : firstBuilding, 0, indoorUndergroundLayer(flavor), indoorFootprintLayer(flavor, SOURCE), ...indoorLayers(flavor))
  // Under the places, which win a collision with a door; the floor plan's labels over all.
  const firstPoi = out.findIndex(l => l.type === 'symbol' && l['source-layer'] === 'poi')
  out.splice(firstPoi < 0 ? out.length : firstPoi, 0, ...fixtures)
  out.push(...labels)
  return out
}

/** The dots go under the lowest POI layer, so any badge drawn covers its own dot. */
function withPoiDots(layers: any[]): any[] {
  const dots = poiDotLayer(layers)
  if (!dots) return layers
  const at = layers.findIndex(l => l['source-layer'] === 'poi')
  return [...layers.slice(0, at), dots, ...layers.slice(at)]
}

/**
 * Point the 3D buildings at Barrelman's source, and add the roof-colour layer.
 *
 * The basemap's own building layer cannot tell a part-mapped building's outline
 * from its parts — see `DETAIL_SOURCE` — so the extrusion reads from
 * Barrelman instead, where the outline carries `hide_3d` and the filter the
 * spec already has (`["!has", "hide_3d"]`, MapTiler's own) finally bites.
 *
 * Done here rather than in `convert-basemap-style.mjs` for the same reason the
 * detail layers are: that script regenerates `spec.json` wholesale from
 * MapTiler's style, and which source a layer reads is Parchment's decision, not
 * theirs. It also keeps the source names in one module.
 *
 * The flat `Building` fill is left on the basemap. An outline and a part painted
 * the same flat colour on top of one another are indistinguishable from one
 * shape, so the doubling costs nothing there.
 */
function useBarrelmanBuildings(layers: any[], flavor: FlavorId, paint: BuildingPaint): any[] {
  // Until the source is known to answer, the buildings stay on the basemap —
  // doubled where a building is mapped in parts, which is the fault this fixes,
  // but present. Pointed at a source that 404s there would be none at all. See
  // `barrelman-buildings.ts`.
  if (!barrelmanBuildingsReady()) return layers

  const at = layers.findIndex(l => l.type === 'fill-extrusion')
  if (at < 0) return layers

  // The bundle normally; `buildings_3d` alone on a Barrelman without bundles.
  const source = barrelmanBuildingsTiles() === BUILDING_3D_TILES ? BUILDINGS_SOURCE : DETAIL_SOURCE
  const fromBarrelman = (layer: any) => ({
    ...layer,
    source,
    'source-layer': BUILDING_3D_TILES,
    // The same outlines have to go from here too, or the layer draws an edge
    // around a building that is no longer extruded under it.
    filter: ['!has', 'hide_3d'],
  })

  // The roofline stand-in outlines whatever is extruded, so it follows the
  // extrusion to the same source. Left on the basemap it would trace the
  // footprints of the part-mapped outlines that are now hidden — an edge with
  // no building inside it — and miss the parts that replaced them.
  layers = layers.map(l => (l.id === BUILDING_ROOF_EDGE_LAYER ? fromBarrelman(l) : l))

  const buildings = fromBarrelman(layers[at])
  // OSM records `roof:colour` apart from `building:colour`, and the building's kind: both are Barrelman's to give.
  const painted = {
    ...buildings,
    paint: {
      ...buildings.paint,
      // Falling back to the wall colour rather than to the flavor's plain
      // building: a building that records only `building:colour` should wear
      // it on the roof too, not band at the roofline.
      'fill-extrusion-roof-color': paintedBuildingColor(flavor, paint, ['roof_colour', 'colour']),
      'fill-extrusion-facade-style': buildingFacadeStyle(),
    },
  }

  return [...layers.slice(0, at), painted, ...layers.slice(at + 1)]
}

/**
 * Splice in the layers that are ours rather than MapTiler's; see
 * `detail-layers.ts` for why they are not in the spec.
 *
 * Parking goes under the pedestrian block, which is itself under the roads: a
 * lot is the lowest paving on the street, and a path crossing one should draw
 * over it. Trees go above the buildings, because a tree is an object standing
 * on the ground rather than part of it — and because that is where the 3D form
 * has to sit, so the flat and the modelled versions occupy the same slot.
 */
function spliceDetailLayers(layers: any[], flavor: FlavorId, hdRoads: boolean, detailLabel: DetailLabelStyle, mapStyle?: MapStyleId): any[] {
  const out = [...layers]

  const stadium = out.findIndex(l => l.id === 'Stadium')
  if (stadium >= 0) out.splice(stadium + 1, 0, ...plantedAreaLayers(flavor), ...trackLayers(flavor), ...pitchLayers(flavor))

  // A resort's snow lies under its glaciers and woods, so only open ground shows it;
  // the runs are cut through those woods, and the rivers cross over them.
  const glacier = out.findIndex(l => l.id === 'Glacier')
  if (glacier >= 0) out.splice(glacier, 0, ...skiAreaLayers(flavor))
  const river = out.findIndex(l => l.id === 'River tunnel')
  if (river >= 0) out.splice(river, 0, ...pisteLayers(flavor))

  const minorRoad = out.findIndex(l => l.id === 'Minor road')
  if (minorRoad >= 0) out.splice(minorRoad + 1, 0, racewayLayer(flavor, out[minorRoad]))

  const cablecar = out.findIndex(l => l.id === 'Cablecar')
  if (cablecar >= 0) out.splice(cablecar, 0, ...liftLayers(flavor, SOURCE))
  for (const id of BASEMAP_AERIALWAY_LAYERS) {
    const at = out.findIndex(l => l.id === id)
    if (at >= 0) out.splice(at, 1)
  }
  const roadLabels = out.findIndex(l => l.id === 'Road labels')
  const roadName = out[roadLabels]?.layout?.['text-field'] ?? ['get', 'name']
  if (roadLabels >= 0) {
    const l = out[roadLabels]
    out[roadLabels] = { ...l, filter: combineFilters([l.filter, ['!=', ['get', 'class'], 'aerialway']]) }
  }

  // Golf surfaces go over the basemap's sand, which would otherwise paint
  // every bunker yellow, and the holes over its water, which they cross.
  const sand = out.findIndex(l => l.id === 'Sand')
  if (sand >= 0) out.splice(sand + 1, 0, ...golfSurfaceLayers(flavor))
  const water = out.findIndex(l => l.id === 'Water')
  if (water >= 0) out.splice(water + 1, 0, ...golfHoleLayers(flavor))

  const beforePeds = out.findIndex(l => l.id === 'Pedestrian area outline')
  out.splice(beforePeds < 0 ? out.length : beforePeds, 0, ...parkingLayers(flavor))

  // Coaster tracks stand over the paths and the elevated roads they cross,
  // and under every building — a station roof or a shed over the track
  // covers it — and so under every label too.
  const firstBuilding = out.findIndex(
    l => l['source-layer'] === 'building' || l['source-layer'] === BUILDING_3D_TILES,
  )
  // Monorails share the slot: an elevated beam passes over the bridges it crosses.
  out.splice(
    firstBuilding < 0 ? out.length : firstBuilding,
    0,
    ...monorailLayers(flavor, SOURCE),
    ...coasterTrackLayers(flavor),
  )

  // Both building source-layers: the flat fill still reads the basemap's
  // `building`, the extrusions read Barrelman's `buildings_3d`, and the trees go
  // above the last of either. Matching only the basemap's name would put them
  // between the two and bury every tree under the buildings.
  const lastBuilding = out
    .map(l => (l['source-layer'] === 'building' || l['source-layer'] === BUILDING_3D_TILES))
    .lastIndexOf(true)
  out.splice(lastBuilding < 0 ? out.length : lastBuilding + 1, 0, ...treeLayers(flavor), ...landmarkLayers(), ...readOnlyDetailLayers())

  // Hole numbers and pins sit under every basemap label.
  const firstLabel = out.findIndex(l => l.id === 'River labels')
  out.splice(firstLabel < 0 ? out.length : firstLabel, 0, ...golfLabelLayers(flavor, detailLabel), ...skiLabelLayers(flavor, detailLabel, SOURCE, roadName))

  // Each tint goes straight over the road it repaints, so it covers the
  // asphalt and stays under that road's casing, its markings and every label.
  // Descending, because splicing shifts everything after the insertion point.
  const roadWidth = (id: string) => out.find(l => l.id === id)?.paint?.['line-width']
  const tints = cyclingWaysLayers(flavor, roadWidth)
  for (const { above, layer } of tints.reverse()) {
    const at = out.findIndex(l => l.id === above)
    if (at >= 0) out.splice(at + 1, 0, layer)
  }

  // The markings go over every tint of their band, since they describe the
  // street rather than any one rung of it — and they follow that street across
  // the split, so a marking on a deck is drawn on the deck and one at grade
  // stays under it.
  for (const bridge of [false, true]) {
    const band = new Set(
      tints.filter(t => t.street && t.bridge === bridge).map(t => t.layer.id),
    )
    const last = out.map(l => band.has(l.id)).lastIndexOf(true)
    if (last >= 0) {
      out.splice(last + 1, 0, ...cyclingStrokeLayers(flavor, roadWidth, bridge))
    }
  }

  // Treads go over the path and every tint of it, so a bike-designated stair
  // still reads as a stair.
  for (const { above, layer } of stepsLayers(out)) {
    const last = out.map(l => l.id === above || l.id.startsWith(`${above} (`)).lastIndexOf(true)
    if (last >= 0) out.splice(last + 1, 0, layer)
  }


  // Lane geometry goes on each band of the road network: the ground's under the
  // first bridge and under the track crossing it, the bridges' over the last.
  const bridges = bridgeBandIndex(out)
  // The signals' 3D masts stand on their glyphs whether or not the lanes are drawn.
  if (!hdRoads || bridges === undefined) {
    const labels = out.findIndex(l => l.type === 'symbol')
    out.splice(labels < 0 ? out.length : labels, 0, signalLayer(flavor))
    return [...out, keepDetailLayer(ROAD_GLYPH_TILES)]
  }
  const rails = Math.min(bridges, ...[out.findIndex(l => l.id === RAIL_AT_GRADE[0])].filter(i => i >= 0))
  const tunnels = tunnelledTrack(out)
  out.splice(rails, 0, ...tunnels)
  const roads = asphaltRoads(liftedTrack(out), flavor, mapStyle)
  // Found again in the result: asphaltRoads adds layers (cycle tracks) ahead of the tunnels.
  const lastTunnel = tunnels.at(-1)?.id
  const ground = lastTunnel ? roads.findIndex(l => l.id === lastTunnel) + 1 : roads.findIndex(l => l.id === out[rails]?.id)
  const decks = aboveBridgesIndex(roads)
  if (decks !== undefined) roads.splice(decks, 0, ...roadMarkingLayers(flavor, true, mapStyle))
  roads.splice(ground, 0, ...roadMarkingLayers(flavor, false, mapStyle))
  return roads
}

/** The basemap's railway lines at grade, the first of which the lane geometry goes under. */
const RAIL_AT_GRADE = ['Major rail', 'Major rail hatching', 'Minor rail', 'Minor rail hatching']
/** Of those, the ones that also draw light rail and trams in tunnels, which stay under the road. */
const RAIL_WITH_TUNNELS = ['Minor rail', 'Minor rail hatching']
const IN_TUNNEL = ['==', ['get', 'brunnel'], 'tunnel']

/** Copies of the track layers that draw tunnels, for tunnels alone, to stay under the lane geometry. */
function tunnelledTrack(layers: any[]): any[] {
  return layers.filter(l => RAIL_WITH_TUNNELS.includes(l.id))
    .map(l => ({ ...l, id: `${l.id} tunnel`, filter: ['all', l.filter, IN_TUNNEL], metadata: { ...l.metadata, [BELOW_LANES]: true } }))
}

/** The track layers lifted over the lane geometry, tunnels left to their copies under it. */
function liftedTrack(layers: any[]): any[] {
  return layers.map(l => (RAIL_WITH_TUNNELS.includes(l.id) ? { ...l, filter: ['all', l.filter, ['!', IN_TUNNEL]] } : l))
}


/** The full street basemap. */
export function buildMapStyle(options: BasemapStyleOptions): StyleSpecification {
  const { tileServerUrl, theme, mapStyle, lang, categoryColors, poiStyle, hdRoads, decks } = options
  const flavor: FlavorId = theme === 'dark' ? 'dark' : 'light'

  return {
    version: 8,
    name: `Parchment ${flavor}`,
    glyphs: `${origin()}${GLYPHS_PATH}`,
    sprite: `${origin()}${SPRITE_PATH}`,
    sources: {
      [SOURCE]: vectorSource(tileServerUrl),
      ...detailSources(source => detailTileUrl(tileServerUrl, source, !!decks)),
      ...(barrelmanBuildingsTiles() === BUILDING_3D_TILES
        ? {
            [BUILDINGS_SOURCE]: {
              type: 'vector' as const,
              tiles: [buildTileUrl(tileServerUrl, BUILDING_3D_TILES)],
              minzoom: 14,
              maxzoom: 16,
              promoteId: PROMOTED_REFS,
            },
          }
        : {}),
      [INDOOR_SOURCE]: indoorSource(source => buildTileUrl(tileServerUrl, source)),
      [NEIGHBOURHOOD_SOURCE]: neighbourhoodSource(buildTileUrl(tileServerUrl, NEIGHBOURHOOD_TILES)),
      ...globeSources(origin()),
      [ABORIGINAL_LANDS_SOURCE]: aboriginalLandsSource(buildTileUrl(tileServerUrl, ABORIGINAL_LANDS_TILES)),
    },
    state: { ...indoorState(), ...campusState() },
    sky: themeSky(mapStyle, flavor),
    layers: buildLayers({ flavor, categoryColors, lang, poiStyle, hdRoads, mapStyle }).map(hidingReplaced),
  } as StyleSpecification
}

/**
 * Satellite / hybrid: the user's imagery stack, with the basemap's labels over
 * it in hybrid mode. The photographed streets are the street lines.
 *
 * Hybrid always uses the dark flavor's labels regardless of app theme: the
 * ground here is imagery, always busy and mid-to-dark, not a flavor's own
 * background.
 */
export function buildSatelliteStyle(
  options: BasemapStyleOptions & {
    hybrid?: boolean
    imagery: readonly ImagerySource[]
    /** The bridge decks' tiles, read to raise names onto a 3D mesh's bridges. */
    deckSource?: boolean
  },
): StyleSpecification {
  const { tileServerUrl, hybrid = false, mapStyle, lang, categoryColors, poiStyle, hdRoads, imagery, decks, deckSource } = options

  const stack = imageryStyle(imagery)
  const sources: StyleSpecification['sources'] = { ...stack.sources }
  const layers: StyleSpecification['layers'] = [...stack.layers]

  if (hybrid) {
    sources[SOURCE] = vectorSource(tileServerUrl)
    sources[GLOBE_SOURCE] = globeSources(origin())[GLOBE_SOURCE]
    const overlay = buildLayers({
      flavor: 'dark',
      categoryColors,
      lang,
      poiStyle,
      hdRoads,
      mapStyle,
    }).filter(
      l =>
        (l.type === 'symbol' && (l as any).source === SOURCE) ||
        (l as any)['source-layer'] === GLOBE_NAMES,
    )
    layers.push(...overlay)
    if (deckSource) {
      sources[DETAIL_SOURCE] = detailSources(source => detailTileUrl(tileServerUrl, source, !!decks))[DETAIL_SOURCE]
      layers.push(keepDetailLayer(BRIDGE_DECK_TILES))
    }
  }

  return {
    version: 8,
    name: hybrid ? 'Parchment hybrid' : 'Parchment satellite',
    ...(hybrid ? { state: { ...indoorState(), ...campusState() } } : {}),
    // Daylight regardless of app theme, for the same reason hybrid's labels are
    // fixed: the ground here is aerial photography, taken in the day.
    sky: themeSky(mapStyle, 'light'),
    glyphs: `${origin()}${GLYPHS_PATH}`,
    sprite: `${origin()}${SPRITE_PATH}`,
    sources,
    layers,
  } as StyleSpecification
}


