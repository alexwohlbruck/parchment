/**
 * The basemap's invariants.
 *
 * The spec and both token maps are generated from MapTiler's styles by
 * `scripts/convert-basemap-style.mjs`, so these assert the things a
 * regeneration could quietly break — an unresolved token, a font stack we
 * have no glyphs for, an icon the sprite lacks. Each of those still renders
 * *something*, which is exactly why they need asserting rather than eyeballing.
 */
import { registerForkSpec } from './test-fork-spec'
import { aboveTunnelsIndex } from './brunnel'
import { describe, test, expect, beforeEach, afterEach } from 'vitest'
import { readFileSync, existsSync } from 'node:fs'
import { resolve as resolvePath } from 'node:path'
import { validateStyleMin, featureFilter, expression, latest } from '@maplibre/maplibre-gl-style-spec'
import { FIXTURE_DOTS_LAYER, FIXTURE_LAYER, FIXTURE_ZOOMS, fixtureLayers } from './fixture-layers'
import {
  buildMapStyle,
  buildSatelliteStyle,
  buildLayers,
  MAX_PITCH,
  SOURCE,
  maplibreProjection,
} from './build'
import { buildRoadsOnlyStyle } from './roads-only'
import { BUILDING_ROOF_EDGE_LAYER } from './building-paint'
import { layerGroups } from './layer-groups'
import { poiBadgeColors, poiBadgeTint } from './tokens'
import { INDOOR_SOURCE } from './indoor-layers'
import { hidingReplaced } from '@/lib/map-objects/landmarks/landmarks'
import {
  DETAIL_SOURCE, DETAIL_TILES, BUILDING_3D_TILES, COASTER_TRACK_TILES, READ_ONLY_DETAIL_TILES,
  GOLF_SURFACE_LAYER, GOLF_HOLE_LAYER, GOLF_HOLE_LABEL_LAYER, GOLF_PIN_LAYER, DISC_GOLF_BASKET_LAYER,
} from './detail-layers'
import { MONORAIL_LAYER, MONORAIL_CASING_LAYER } from './monorail-layers'
import {
  pisteColor, PISTE_ICON, SKI_AREA_LAYER, PISTE_LAYER, PISTE_LABEL_LAYER, LIFT_LAYER, LIFT_LABEL_LAYER,
  PISTE_SYMBOL_LAYER, BASEMAP_AERIALWAY_LAYERS,
} from './ski-layers'
import { TRACK_SURFACE_LAYER, TRACK_LANE_LAYER, RACEWAY_LAYER } from './track-layers'
import { STEPS_LAYER, STEPS_BRIDGE_LAYER } from './steps-layers'
import { setBarrelmanBuildingsReady } from './barrelman-buildings'
import spec from './spec.json'
import { TRANSIT_POI_CLASSES } from './transit-poi.mjs'
import { CYCLING_SUFFIX } from './cycling.mjs'
import { slotBeforeId } from '@/lib/map/style/layer-slots'
import {
  CYCLING_WAYS_LAYER_IDS,
  CYCLING_WAYS_SUFFIX,
  scaleOutputs,
} from './cycling-layers'
import { BUILDING_PASTELS, BUILDING_TINT } from './building-color.mjs'
import { terrainSource } from './terrain'
import { TREE_OPACITY } from './detail-layers'
import { getCustomColorTint } from '@/lib/color/color-tint'
import { ROAD_SURFACE_TILES, ROAD_MARKING_TILES, ROAD_GLYPH_TILES } from './road-markings'
import { ENGINE_PROJECTIONS, MapEngine, MapProjection } from '@/types/map.types'
import lightTokens from './tokens.light.json'
import darkTokens from './tokens.dark.json'

const opts = { tileServerUrl: 'https://example.test/tiles' } as any
const HERE = resolvePath(__dirname)
const WEB = resolvePath(HERE, '../../..')

const layers = (spec as any).layers as any[]
const light = lightTokens as Record<string, string>
const dark = darkTokens as Record<string, string>

/** Source-layers present in our OpenMapTiles basemap.pmtiles. */
const OMT_SOURCE_LAYERS = new Set([
  'aerodrome_label', 'aeroway', 'boundary', 'building', 'housenumber',
  'landcover', 'landuse', 'mountain_peak', 'park', 'place', 'poi',
  'transportation', 'transportation_name', 'water', 'water_name', 'waterway',
])

function collectStrings(value: unknown, out: string[] = []): string[] {
  if (typeof value === 'string') out.push(value)
  else if (Array.isArray(value)) value.forEach(v => collectStrings(v, out))
  else if (value && typeof value === 'object') Object.values(value).forEach(v => collectStrings(v, out))
  return out
}

describe('converted spec', () => {
  test('every layer targets a source-layer our tiles actually carry', () => {
    for (const l of layers) {
      if (!l['source-layer']) continue
      expect(OMT_SOURCE_LAYERS, `${l.id} → ${l['source-layer']}`).toContain(l['source-layer'])
    }
  })

  test('every layer reads our tile source', () => {
    for (const l of layers) {
      if (!l.source) continue
      expect(l.source, l.id).toBe('openmaptiles')
    }
  })

  test('layer ids are unique', () => {
    const ids = layers.map(l => l.id)
    expect(new Set(ids).size).toBe(ids.length)
  })

  /**
   * An unresolved `"@token"` reaches MapLibre as a literal string, which is
   * not a colour — the layer is rejected and silently never draws.
   */
  test('every token the spec references resolves in both flavors', () => {
    const referenced = new Set(
      collectStrings(layers).filter(s => s.startsWith('@')).map(s => s.slice(1)),
    )
    expect(referenced.size).toBeGreaterThan(50)
    const missingLight = [...referenced].filter(t => !(t in light))
    const missingDark = [...referenced].filter(t => !(t in dark))
    expect(missingLight).toEqual([])
    expect(missingDark).toEqual([])
  })

  test('the two flavors define exactly the same tokens', () => {
    expect(Object.keys(dark).sort()).toEqual(Object.keys(light).sort())
  })

  /**
   * A tunnel is under the ground, and the only thing on the map that says so is
   * that the ground shows through it. Every tunnelled way has to be in on it —
   * a road tunnel drawn at full strength beside a translucent rail one reads as
   * a road, not as a tunnel.
   */
  test('every tunnelled way lets the ground through', () => {
    const tunnels = layers.filter(l => /tunnel/i.test(l.id) && l.type === 'line')
    expect(tunnels.length).toBeGreaterThan(4)
    for (const layer of tunnels) {
      const opacity = layer.paint?.['line-opacity']
      expect(typeof opacity, layer.id).toBe('number')
      expect(opacity, layer.id).toBeLessThanOrEqual(0.6)
    }
  })
})

/**
 * The elevation source is shared by both engines, so the things that make it
 * readable by both are the things worth pinning.
 */
describe('terrain source', () => {
  const src = terrainSource()

  test('is terrarium-encoded, which is what both engines can read', () => {
    // Mapbox's own DEM needs a Mapbox token and so cannot serve MapLibre;
    // terrarium is the encoding they have in common.
    expect(src.encoding).toBe('terrarium')
    expect(src.type).toBe('raster-dem')
  })

  test('declares the 512 px tiles the archive serves', () => {
    // A wrong tile size does not error; the terrain just comes out garbled.
    expect(src.tileSize).toBe(512)
  })

  test('needs no API key', () => {
    for (const url of src.tiles) {
      expect(url).not.toMatch(/token|key|access/i)
      expect(url).toMatch(/^https:\/\//)
    }
  })
})

describe('flavors', () => {
  /**
   * Dark is read out of MapTiler's own Streets Dark rather than derived, so
   * the ground genuinely differs. If a regeneration ever fell back to light
   * values wholesale this would catch it.
   */
  test('dark is not a copy of light', () => {
    const differing = Object.keys(light).filter(t => light[t] !== dark[t])
    expect(differing.length).toBeGreaterThan(Object.keys(light).length * 0.6)
  })

  /**
   * Every layer's dark colour has to be the one MapTiler paints it, not one it
   * inherited from an unrelated layer that happened to agree in daylight.
   *
   * This is the invariant the tokenizer exists to hold and the one it quietly
   * broke: it deduplicated on the light colour alone, so the first layer to
   * claim a colour also decided what everything else painted that colour would
   * look like at night. White is where that bites — MapTiler paints sixteen
   * unrelated things white in daylight, and all sixteen took glacier blue,
   * including minor roads, runways, cable cars, and the halo behind every
   * label on the map. Nothing about the light map changed, so nothing showed
   * it except the night map looking oddly blue.
   *
   * Checked against the vendored source rather than against a snapshot,
   * because a snapshot of the wrong values is just as green.
   */
  test('a dark colour belongs to its own layer, not to whichever shared its light one', () => {
    const vendor = (file: string) =>
      JSON.parse(readFileSync(resolvePath(WEB, 'scripts/vendor', file), 'utf8'))
    const darkStyle = vendor('maptiler-streets-v2-dark.json')
    const byId = new Map<string, any>(darkStyle.layers.map((l: any) => [l.id, l]))

    /** Every colour literal in a value, in document order — the pairing order. */
    const colorsIn = (value: any, out: string[] = []): string[] => {
      if (typeof value === 'string' && /^(#|rgba?\(|hsla?\()/.test(value.trim())) out.push(value.trim())
      else if (Array.isArray(value)) value.forEach(v => colorsIn(v, out))
      else if (value && typeof value === 'object') Object.values(value).forEach(v => colorsIn(v, out))
      return out
    }
    const tokensIn = (value: any, out: string[] = []): string[] => {
      if (typeof value === 'string' && value.startsWith('@')) out.push(value.slice(1))
      else if (Array.isArray(value)) value.forEach(v => tokensIn(v, out))
      else if (value && typeof value === 'object') Object.values(value).forEach(v => tokensIn(v, out))
      return out
    }

    /**
     * Tokens we author rather than lift — the tail of `convert-basemap-style`
     * overwrites these after tokenizing, so MapTiler's value is not the answer
     * for them and never was.
     *
     * `sand_fill_color` is the one that is lifted and then overridden, through
     * `DARK_OVERRIDES`: MapTiler paints a night beach in cyan, which on our
     * palette read as turquoise rather than as sand. Anything else added to
     * that map and present in both styles has to be listed here too, or this
     * test will report our own deliberate value as a drift from theirs.
     *
     * `label_` is the whole label system — ink and halo both. MapTiler
     * letters in near-black over a traced outline; ours is authored after
     * Apple's, so their values are not the answer for any of it.
     *
     * The planted family goes the same way through `DARK_FOLIAGE`: theirs is
     * blue at the ground's own lightness, which hides a wooded county. So does
     * the rest of the night land, through `DARK_LAND`. Night water names are
     * lifted off MapTiler's ink, which sits a shade from the water it names.
     */
    const authored =
      /^(poi_|road_|label_|shield_ink|path_surface|path_casing|building_3d_|building_roof_edge$|sand_fill_color$|(wood|grass|stadium|cemetery)_fill_color$|stadium_outline_color$|background_|residential_|industrial_|airport_zone_|school_|hospital_|pier_|bridge_outline_|water_|(river|lake|ocean)_labels_text_color|ferry_text_color$|river_line|aqueduct_line|major_rail_|building_fill_)/

    const wrong: string[] = []
    let checked = 0
    for (const layer of layers) {
      const source = byId.get(layer.id)
      if (!source) continue
      for (const section of ['paint', 'layout'] as const) {
        for (const [prop, value] of Object.entries(layer[section] ?? {})) {
          const expected = colorsIn(source[section]?.[prop])
          const used = tokensIn(value)
          // Only where both sides carry the same number of colours: our layer
          // rewrites (shields, POIs, pedestrian surfaces) deliberately diverge.
          if (!used.length || used.length !== expected.length) continue
          used.forEach((token, i) => {
            if (authored.test(token)) return
            checked++
            if (dark[token] !== expected[i]) {
              wrong.push(`${layer.id}.${prop}[${i}] is ${dark[token]}, MapTiler paints ${expected[i]}`)
            }
          })
        }
      }
    }

    // A floor, so a change that silently stops pairing anything at all — a
    // renamed layer, a restructured section — fails here instead of passing
    // vacuously with an empty `wrong`. Under the ~36 lifted colours left once
    // the authored ones are set aside, with room to author a few more.
    expect(checked).toBeGreaterThan(25)
    expect(wrong).toEqual([])
  })

  test('night foliage carries its hue, not its lightness', () => {
    const ground = dark.background_background_color
    const hue = (color: string) => Number(/hsla?\(\s*([\d.]+)/.exec(color)?.[1])
    const apart = (a: number, b: number) => Math.min(Math.abs(a - b), 360 - Math.abs(a - b))
    // Grass is the one that draws at half opacity, so the ground is half of
    // what it lands as; see the `Grass` layer's `fill-opacity`.
    const onMap: Record<string, string | Rgb> = {
      wood_fill_color: dark.wood_fill_color,
      grass_fill_color: mix(dark.grass_fill_color, ground),
      stadium_fill_color: dark.stadium_fill_color,
    }

    for (const [token, landed] of Object.entries(onMap)) {
      expect(apart(hue(dark[token]), hue(ground)), `${token} hue`).toBeGreaterThan(40)
      const ratio = relativeLuminance(landed) / relativeLuminance(ground)
      expect(ratio, `${token} luminance`).toBeGreaterThan(0.8)
      expect(ratio, `${token} luminance`).toBeLessThan(1.25)
    }
  })

  test('the ground inverts between flavors', () => {
    const bg = Object.keys(light).filter(k => k.startsWith('background_'))
    expect(bg.length).toBeGreaterThan(0)
    for (const token of bg) {
      // Light grounds are pale, dark grounds are not. hsl lightness is the
      // third component of every value MapTiler writes.
      const l = Number(/,\s*([\d.]+)%\)/.exec(light[token])?.[1])
      const d = Number(/,\s*([\d.]+)%\)/.exec(dark[token])?.[1])
      expect(l, `light ${token}`).toBeGreaterThan(60)
      expect(d, `dark ${token}`).toBeLessThan(40)
    }
  })

  test('POI tints come from the app category palette, not a literal', () => {
    // `poi_v4_*` are real colours, deliberately: they are MapTiler's own
    // family palette, copied for the glyph-only treatment rather than
    // tracking ours. The rest name a category and resolve through the live
    // palette — raw for the label, tinted for the badge's plate, ink and ring.
    const categories = Object.keys(light).filter(
      k =>
        k.startsWith('poi_') &&
        !k.startsWith('poi_v4_') &&
        // Real colours, not categories: the label halo, the badge's lift, and
        // transit blue — a stop is wayfinding rather than a category.
        !['poi_halo', 'poi_lift'].includes(k) &&
        !k.startsWith('poi_transit_'),
    )
    expect(categories).toContain('poi_plate_food_and_drink')
    expect(categories).toContain('poi_ink_default')
    for (const c of categories) expect(light[c], c).toMatch(/^@@category-(plate|ink|ring):/)
  })

  /**
   * Mapbox Standard letters a POI name in the same colour as its glyph, over a
   * halo that inverts with the theme. The app's search-result markers already
   * do this; the basemap has to agree or the two disagree on screen.
   */
  test('the POI label halo inverts between flavors', () => {
    expect(light.poi_halo).toBe('#FFFFFF')
    expect(dark.poi_halo).toBe('#0D0D0D')
  })

  /**
   * The badge's lift inverts too. A cast shadow is a daylight idea: behind a
   * pale badge on dark ground a dark blur does nothing, so night gets a faint
   * light bloom doing the same job.
   */
  test('the badge lift inverts between flavors', () => {
    expect(light.poi_lift).toMatch(/^rgba\(0,\s*0,\s*0/)
    expect(dark.poi_lift).toMatch(/^rgba\(255,\s*255,\s*255/)
  })
})

/**
 * The badge treatment: a category-coloured disc with the glyph knocked out of
 * it, the marker search results and saved places already use.
 *
 * It is ONE symbol layer. It began as a circle layer with a glyph layer over
 * it, and the two could never be kept together — circle layers take no part in
 * collision, so either a culled glyph left an empty disc behind or
 * `icon-allow-overlap` kept every glyph and the badges piled up. The disc is
 * baked into the sprite image now (`build-sprite.mjs`), so a badge is an
 * ordinary icon that MapLibre places like any other.
 */
describe('badge POI treatment', () => {
  const poi = layers.filter(l => l['source-layer'] === 'poi' && l.type === 'symbol')

  test('every family draws in one POI layer, beside the stations', () => {
    expect(poi.map(l => l.id)).toEqual(['POI', 'Station'])
  })

  test('no circle layer survives — the badge is its own image', () => {
    expect(layers.some(l => l.type === 'circle' && l['source-layer'] === 'poi')).toBe(false)
  })

  test.each(poi.map(l => [l.id, l]))('%s: draws the badge form of its icon', (_id, l: any) => {
    const image = JSON.stringify(l.layout['icon-image'])
    // A disc for places, a square plate for transit stops.
    expect(image).toContain('badge-')
    expect(image).toContain('tile-')
    // Places are drawn at the size the art was baked at — scaling a badge
    // scales its disc. Transit plates are the one deliberate exception.
    const size = l.layout['icon-size']
    expect(Array.isArray(size) ? size[0] : size).toBe(Array.isArray(size) ? 'case' : 1)
    if (Array.isArray(size)) expect(size[size.length - 1]).toBe(1)
  })

  test.each(poi.map(l => [l.id, l]))('%s: the badge name carries its colours', (_id, l: any) => {
    // A badge is four colours and a symbol layer offers two, so the image is
    // named rather than tinted and `poi-badge.ts` composites it. The name has
    // to carry a plate, an ink and a lift, or there is nothing to draw with.
    const image = JSON.stringify(l.layout['icon-image'])
    expect(image).toContain('@poi_plate_')
    expect(image).toContain('@poi_ink_')
    expect(image).toContain('@poi_lift')
  })

  /**
   * A place's name is lettered in its badge's ink — the glyph's colour, not
   * the plate's, since the plate is a pale tint and unreadable as lettering.
   * A transit stop's is the deliberate exception: Apple tints the mark and
   * letters the stop like a place, and lettering a station in transit blue
   * put it on the same rung as the café next door.
   */
  test.each(poi.map(l => [l.id, l]))('%s: places letter in their ink, stops in the place ink', (_id, l: any) => {
    const ink = JSON.stringify(l.paint['text-color'])
    expect(ink).toContain('@label_ink_strong')
    // `Station` draws stops and nothing else, so it has no category arm.
    if (l.id !== 'Station') expect(ink).toContain('@poi_ink_')
    expect(ink).not.toContain('@poi_transit_ink')
  })

  test.each(poi.map(l => [l.id, l]))('%s: nothing tints the badge at draw time', (_id, l: any) => {
    // Both of these are inherited from MapTiler and both are dead against a
    // full-colour image. Left in they are misleading, and they keep MapTiler's
    // own family tokens alive in the token file.
    expect(l.paint['icon-color']).toBeUndefined()
    expect(l.paint['icon-halo-color']).toBeUndefined()
    expect(l.paint['icon-halo-width']).toBeUndefined()
  })

  /**
   * The whole reason for baking the disc into the image. Forcing icons to
   * draw is what piled badges on top of each other; now that a badge is one
   * object, collision can do its job.
   */
  test.each(poi.map(l => [l.id, l]))('%s: collision is left to the engine', (_id, l: any) => {
    expect(l.layout['icon-allow-overlap']).toBe(false)
    expect(l.layout['icon-ignore-placement']).toBe(false)
  })

  test.each(poi.map(l => [l.id, l]))('%s: name sits under the badge', (_id, l: any) => {
    expect(l.layout['text-anchor']).toBe('top')
    expect(l.layout['text-offset']).toEqual([0, 1.1])
    expect(l.layout['text-size']).toBe(13)
    // The badge outlives its label in a collision, so a dense block keeps its
    // icons instead of going blank.
    expect(l.layout['text-optional']).toBe(true)
  })

  /**
   * Every icon a POI layer can ask for needs a badge form in the sheet, or the
   * `coalesce` falls through and the POI draws nothing at all.
   */
  test('every badge image the style asks for exists in the sprite', () => {
    const sprite = JSON.parse(
      readFileSync(resolvePath(WEB, 'public/sprites/parchment.json'), 'utf8'),
    )
    const badges = Object.keys(sprite).filter(k => k.startsWith('badge-'))
    expect(badges.length).toBeGreaterThan(200)
    for (const name of Object.keys(sprite)) {
      // Both plate forms are themselves badges — there is no badge of a badge.
      if (name.startsWith('badge-') || name.startsWith('tile-')) continue
      // A badge is a knocked-out SDF glyph, so only SDF art has one. The route
      // shields are full-colour rasters and are never worn as badges.
      if (!sprite[name].sdf) continue
      if (name === 'dot' || name === 'oneway') continue
      expect(sprite[`badge-${name}`], `badge-${name}`).toBeTruthy()
    }
  })

  /**
   * A path crossing a plaza is one pavement. Every casing has to be drawn
   * before every surface, so a plaza's fill covers the casings of the paths
   * inside it and the two read as one surface rather than as a channel scored
   * across the square.
   */
  test('pedestrian casings all draw beneath pedestrian surfaces', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers
    const at = (id: string) => layers.findIndex(l => l.id === id)
    const casings = [at('Pedestrian area outline'), at('Path outline')]
    const surfaces = [at('Pedestrian'), at('Path')]
    for (const c of casings) expect(c).toBeGreaterThan(-1)
    for (const s of surfaces) expect(s).toBeGreaterThan(-1)
    expect(Math.max(...casings)).toBeLessThan(Math.min(...surfaces))
  })

  /**
   * At grade a pavement is the lowest thing on the street. Drawn above the
   * roads it cut across every junction; drawn above the buildings it ran
   * straight through them in a tilted view.
   */
  test('pedestrian surfaces at grade draw beneath roads and buildings', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers
    const at = (id: string) => layers.findIndex(l => l.id === id)
    const ped = ['Pedestrian area outline', 'Path outline', 'Pedestrian', 'Path'].map(at)
    for (const i of ped) expect(i).toBeGreaterThan(-1)
    const firstRoad = at('Minor road outline')
    const firstBuilding = layers.findIndex(l => (l as any)['source-layer'] === 'building')
    expect(firstRoad).toBeGreaterThan(-1)
    expect(firstBuilding).toBeGreaterThan(-1)
    expect(Math.max(...ped)).toBeLessThan(firstRoad)
    expect(Math.max(...ped)).toBeLessThan(firstBuilding)
  })

  /** A footbridge crosses over the road, not under it — but still under buildings. */
  test('elevated paths draw above the roads and below the buildings', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers
    const at = (id: string) => layers.findIndex(l => l.id === id)
    const bridge = at('Path bridge')
    expect(bridge).toBeGreaterThan(-1)
    expect(bridge).toBeGreaterThan(at('Highway'))
    expect(bridge).toBeLessThan(
      layers.findIndex(l => (l as any)['source-layer'] === 'building'),
    )
  })

  /**
   * A deck is the same line as the path, drawn a band higher. A round cap on a
   * line that wide overshoots the bridge's last node by half its width, so the
   * deck ends in a lozenge laid across the junction it joins — cap and casing
   * over the path that carries on out of it.
   */
  test('a deck is cut square, so the path it continues runs out of it', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers as any[]
    const decks = layers.filter(l => l.id.includes('bridge') && l['source-layer'] === 'transportation')
    expect(decks.map(l => l.id)).toContain('Path bridge')
    for (const deck of decks) {
      expect(deck.layout?.['line-cap'], deck.id).toBe('butt')
    }
    // The path itself keeps its round ends: a way that stops mid-block is a
    // stub, not a cut edge.
    for (const id of ['Path', 'Path outline']) {
      expect(layers.find(l => l.id === id)!.layout['line-cap'], id).toBe('round')
    }
    // The surface between the casings is the path's own, so a way does not
    // widen where it is carried.
    const paint = (id: string) => layers.find(l => l.id === id)!.paint
    expect(paint('Path bridge')).toEqual(paint('Path'))
    expect(paint('Path outline bridge')['line-gap-width'])
      .toEqual(paint('Path outline')['line-gap-width'])
  })

  /**
   * What says bridge, once the deck no longer ends in a lozenge, is the edge:
   * the drop either side, drawn heavier and a shade deeper than the casing the
   * path carries at grade.
   */
  test('a deck is edged heavier and deeper than the path it carries', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers as any[]
    const width = (id: string) =>
      (layers.find(l => l.id === id)!.paint['line-width'] as any[]).slice(3)
    const [deck, path] = ['Path outline bridge', 'Path outline'].map(width)
    expect(deck.length).toBe(path.length)
    for (let i = 0; i < deck.length; i += 2) {
      expect(deck[i], `stop z${deck[i]}`).toBe(path[i])
      expect(deck[i + 1], `z${deck[i]}`).toBeGreaterThan(path[i + 1])
    }

    for (const tokens of [lightTokens, darkTokens] as Record<string, string>[]) {
      const lightness = (name: string) => Number(/([\d.]+)%\)/.exec(tokens[name])![1])
      expect(lightness('path_bridge_casing')).toBeLessThan(lightness('path_casing'))
    }
  })

  test('stairs draw treads over their own path band, and only on steps', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers as any[]
    const at = (id: string) => layers.findIndex(l => l.id === id)
    for (const [steps, path] of [[STEPS_LAYER, 'Path'], [STEPS_BRIDGE_LAYER, 'Path bridge']]) {
      expect(at(steps), steps).toBeGreaterThan(at(`${path}${CYCLING_SUFFIX}`))
      expect(layers[at(steps) - 1].id.startsWith(path), steps).toBe(true)
      expect(layers[at(steps)].paint['line-width']).toEqual(layers[at(path)].paint['line-width'])

      const filter = featureFilter(layers[at(steps)].filter, `${steps}.filter`)
      const draws = (properties: Record<string, unknown>) =>
        filter.filter({ zoom: 18 } as any, { type: 2, properties } as any, {} as any)
      const brunnel = path === 'Path' ? {} : { brunnel: 'bridge' }
      expect(draws({ class: 'path', subclass: 'steps', ...brunnel })).toBe(true)
      expect(draws({ class: 'path', subclass: 'footway', ...brunnel })).toBe(false)
      expect(draws({ class: 'path', subclass: 'steps', brunnel: 'tunnel' })).toBe(false)
    }
  })

  /**
   * A deck mapped as an area is the same structure as one mapped as a way —
   * often the same bridge, carrying ways drawn across it — so it takes the same
   * surface and the same edge.
   */
  test('a bridge area is drawn as the deck it is', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers as any[]
    const at = (id: string) => layers.findIndex(l => l.id === id)
    const fill = layers[at('Bridge')]
    const edge = layers[at('Bridge area outline')]
    expect(fill.paint['fill-color']).toBe(lightTokens.path_surface)
    // A structure the water under it shows through is not carrying anything.
    expect(fill.paint['fill-opacity']).toBeUndefined()
    expect(edge.paint['line-color']).toBe(lightTokens.path_bridge_casing)
    expect(edge.paint['line-width'])
      .toEqual(layers[at('Path outline bridge')].paint['line-width'])
    expect(edge.filter).toEqual(fill.filter)
    // The edge under the surface, as every casing in this style is; the deck
    // over the network it crosses and over the casings of what it carries,
    // under the carriageways themselves.
    expect(at('Bridge area outline')).toBeLessThan(at('Bridge'))
    expect(at('Minor road')).toBeLessThan(at('Bridge area outline'))
    expect(at('Minor road outline bridge')).toBeLessThan(at('Bridge area outline'))
    expect(at('Bridge')).toBeLessThan(at('Minor road bridge'))
  })

  /**
   * A bridge is drawn where it is: over what it crosses, on the deck that
   * carries it. Drawn inline with the roads at grade — which is how MapTiler
   * ships it — the deck can only go under them, and an elevated structure with
   * a ground-level street painted across it is not a bridge.
   */
  describe('the elevated road network', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers as any[]
    const at = (id: string) => layers.findIndex(l => l.id === id)
    const RUNGS = ['Minor road', 'Major road', 'Highway']
    const carried = (id: string, properties: Record<string, unknown>) =>
      featureFilter(layers[at(id)].filter, `${id}.filter`)
        .filter({ zoom: 16 } as any, { type: 2, properties } as any, {} as any)

    test('every rung is drawn twice, at grade and on the deck', () => {
      for (const rung of RUNGS) {
        for (const id of [rung, `${rung} outline`]) {
          expect(at(`${id} bridge`), `${id} bridge`).toBeGreaterThan(-1)
        }
      }
    })

    /**
     * Two carriageways of one bridge merge; they do not case their join. And
     * the deck sits between the two, because a deck is the casing for whatever
     * stands on it — under the casings, a bridge carrying four lanes of traffic
     * came out striped with the edge of each one.
     */
    test('the deck stack is cased, then decked, then surfaced', () => {
      const casings = RUNGS.map(r => at(`${r} outline bridge`))
      const surfaces = RUNGS.map(r => at(`${r} bridge`))
      expect(Math.max(...casings)).toBeLessThan(at('Bridge'))
      expect(at('Bridge')).toBeLessThan(Math.min(...surfaces))
      expect(surfaces).toEqual([...surfaces].sort((a, b) => a - b))
    })

    /**
     * The brunnel decides, and nothing else. Barrelman serves the cycling
     * network a `bridge` boolean and no `layer`, so a rule that also lifted
     * `layer > 0` would raise a street out from under its own green tint.
     */
    test('a rung at grade sheds what is carried, and its twin takes it', () => {
      const ground = { class: 'minor' }
      const bridge = { class: 'minor', brunnel: 'bridge' }
      const stacked = { class: 'minor', layer: '1' }
      expect(carried('Minor road', ground)).toBe(true)
      expect(carried('Minor road', bridge)).toBe(false)
      expect(carried('Minor road', stacked)).toBe(true)
      expect(carried('Minor road bridge', ground)).toBe(false)
      expect(carried('Minor road bridge', bridge)).toBe(true)
      expect(carried('Minor road bridge', stacked)).toBe(false)
      // A tunnel belongs to neither: the basemap draws it in its own band.
      expect(carried('Minor road bridge', { class: 'minor', brunnel: 'tunnel' })).toBe(false)
    })

    /**
     * The tint splits on Barrelman's `bridge`, the road on the basemap's
     * `brunnel`. They have to agree, or a tinted street rises into the elevated
     * band while its tint stays below, where the road is no longer drawn.
     */
    test('a tinted street and its road land in the same band', () => {
      const tinted = { highway: 'residential', infra_type: 'bicycle_road' }
      for (const [road, tint] of [
        ['Minor road', `Minor road${CYCLING_WAYS_SUFFIX}`],
        ['Minor road bridge', `Minor road bridge${CYCLING_WAYS_SUFFIX}`],
      ]) {
        for (const brunnel of [{}, { brunnel: 'bridge', bridge: true }]) {
          expect(carried(road, { class: 'minor', ...brunnel }), `${road} ${JSON.stringify(brunnel)}`)
            .toBe(carried(tint, { ...tinted, ...brunnel }))
        }
      }
    })

    /**
     * Rail is carried too, and a viaduct is most of what rail bridges are. Left
     * in the band below, a railway crossing a deck was swallowed by it: the
     * Charing Cross approach over the Thames came out as a blank slab.
     */
    test('a carried railway draws on the deck, over the roads it is carried with', () => {
      for (const id of ['Major rail', 'Minor rail']) {
        expect(at(`${id} bridge`), id).toBeGreaterThan(at('Bridge'))
        expect(at(`${id} bridge`), id).toBeGreaterThan(at('Highway bridge'))
        // The ties stay on their track.
        expect(at(`${id} hatching bridge`)).toBe(at(`${id} bridge`) + 1)
      }
      expect(carried('Major rail', { class: 'rail', brunnel: 'bridge' })).toBe(false)
      expect(carried('Major rail bridge', { class: 'rail', brunnel: 'bridge' })).toBe(true)
      expect(carried('Major rail bridge', { class: 'rail' })).toBe(false)
    })

    test('what is carried draws over the network it crosses', () => {
      for (const rung of RUNGS) {
        expect(at(`${rung} bridge`), rung).toBeGreaterThan(at('Highway'))
        expect(at(`${rung} bridge`), rung).toBeGreaterThan(at('Major rail'))
      }
      // Under the arrows painted on it, and under the footbridges above it.
      expect(at('Highway bridge')).toBeLessThan(at('Oneway'))
      expect(at('Highway bridge')).toBeLessThan(at('Path bridge'))
    })

    /** The same road, a band higher — not a second ramp cut to look similar. */
    test('a carried carriageway is drawn at its rung’s own width', () => {
      for (const rung of RUNGS) {
        for (const id of [rung, `${rung} outline`]) {
          expect(layers[at(`${id} bridge`)].paint['line-width'], id)
            .toEqual(layers[at(id)].paint['line-width'])
        }
      }
    })
  })

  /**
   * A one-way arrow is paint on the roadway, so a building standing over that
   * road hides it. MapLibre draws every layer at or after the first 3D one with
   * depth testing off (`opaquePassCutoff`), so the only way a building can
   * occlude a symbol is for the symbol to be ordered underneath it.
   */
  test('one-way arrows draw beneath the buildings that stand over them', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers
    const at = (id: string) => layers.findIndex(l => l.id === id)
    const oneway = at('Oneway')
    expect(oneway).toBeGreaterThan(-1)
    // Above every road, so the arrow still sits on the tarmac...
    expect(oneway).toBeGreaterThan(at('Highway'))
    expect(oneway).toBeGreaterThan(at('Minor road'))
    // ...and under the footbridges and buildings that cross over it.
    expect(oneway).toBeLessThan(at('Path bridge'))
    expect(oneway).toBeLessThan(
      layers.findIndex(l => (l as any)['source-layer'] === 'building'),
    )
  })

  /** A plaza edge and the path running into it are one line. */
  test('the plaza casing matches the path casing', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers
    const plaza = layers.find(l => l.id === 'Pedestrian area outline')!
    const path = layers.find(l => l.id === 'Path outline')!
    expect(plaza.paint!['line-color']).toEqual(path.paint!['line-color'])
    expect(plaza.paint!['line-width']).toEqual(path.paint!['line-width'])
    expect((plaza as any).minzoom).toBe((path as any).minzoom)
  })

  /** The surface is continuous pavement; dashing it reads as a trail. */
  test('the path surface is solid and matches the plaza fill', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers
    const path = layers.find(l => l.id === 'Path')!
    const plaza = layers.find(l => l.id === 'Pedestrian')!
    expect(path.paint!['line-dasharray']).toBeUndefined()
    expect(path.paint!['line-color']).toBe(plaza.paint!['fill-color'])
  })

  /**
   * A campus or hospital boundary must not paint over what is physically on
   * the ground inside it. NYU's university polygon covers Washington Square
   * Park, and drawn on top it turned the whole park into a pale blue slab.
   */
  test('institutional land use draws beneath natural land cover', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers
    const index = (id: string) => layers.findIndex(l => l.id === id)
    const lastInstitutional = Math.max(...['Cemetery', 'Hospital', 'School'].map(index))
    const firstCover = Math.min(
      ...layers
        .map((l, i) => ((l as any)['source-layer'] === 'landcover' ? i : Infinity)),
    )
    expect(firstCover).toBeLessThan(Infinity)
    expect(lastInstitutional).toBeLessThan(firstCover)
  })

  /**
   * The facade tint is baked into `spec.json` for the walls and computed at
   * runtime for the roof, from the same constant — so editing the constant
   * without re-running the generator leaves the two disagreeing, and a
   * building wears one strength on its roof and another on its walls. That is
   * exactly what happened while the night tint was being brought down: the
   * roofs quietened three times and the facades stayed where they were.
   */
  test('the facade tint in the spec matches the constant it came from', () => {
    for (const flavor of ['light', 'dark'] as const) {
      const baked = JSON.stringify((spec as any).flavorStyles?.[flavor] ?? null)
      const found = [...baked.matchAll(/\["\/",(\d+),\["max"/g)].map(m => Number(m[1]))
      expect(found.length, `${flavor}: no tint found in the spec`).toBeGreaterThan(0)
      for (const amount of found) expect(amount, flavor).toBe(BUILDING_TINT[flavor])
    }
  })

  /**
   * The other half of that rule: a surface is not a zone. Grass draws at half
   * opacity, so anything under it is seen through a green wash — which is what
   * a ballfield and its sand infield looked like when they sat below it.
   */
  test('specific surfaces draw above the grass wash', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers
    const index = (id: string) => layers.findIndex(l => l.id === id)
    expect(index('Grass')).toBeGreaterThan(-1)
    expect(index('Stadium')).toBeGreaterThan(index('Grass'))
    // Sand last of all: it is almost always inside one of the other two.
    expect(index('Sand')).toBeGreaterThan(index('Stadium'))
  })

  /**
   * The two sheets have to describe the same icon at the same size.
   *
   * `width / pixelRatio` is what MapLibre draws, so a mismatch means the map
   * renders at one size on an ordinary display and another on a retina one.
   * That is exactly what happened: `sharp`'s `density` already scales a vector,
   * the builder multiplied by the ratio a second time, and every icon that read
   * its size back from the render — every bare glyph, and every route shield —
   * came out 1.7x too large at @2x. Badges were unaffected, which is why it
   * went unnoticed until the shields landed.
   */
  test('both sprite sheets draw every icon at the same CSS size', () => {
    const at1x = JSON.parse(
      readFileSync(resolvePath(WEB, 'public/sprites/parchment.json'), 'utf8'),
    )
    const at2x = JSON.parse(
      readFileSync(resolvePath(WEB, 'public/sprites/parchment@2x.json'), 'utf8'),
    )
    const cssSize = (e: any) => [e.width / e.pixelRatio, e.height / e.pixelRatio]
    const mismatched = Object.keys(at1x).filter(name => {
      if (!at2x[name]) return false
      const [w1, h1] = cssSize(at1x[name])
      const [w2, h2] = cssSize(at2x[name])
      return w1 !== w2 || h1 !== h2
    })
    expect(mismatched).toEqual([])
  })

  /**
   * Route shields resolve `{network}-{ref_length}` against the sprite and fall
   * back to `default-{ref_length}`. Two things have to hold for that to work.
   */
  describe('route shields', () => {
    const sprite = JSON.parse(
      readFileSync(resolvePath(WEB, 'public/sprites/parchment.json'), 'utf8'),
    )
    const shieldLayer = () =>
      buildMapStyle({ ...opts, theme: 'light' }).layers.find(
        l => l.id === 'Highway shield',
      )!

    /** The fallback is only a fallback if it covers every length that passes the filter. */
    test('a default plaque exists for every ref length the layer allows', () => {
      for (let n = 1; n <= 6; n++) {
        expect(sprite[`default-${n}`], `default-${n}`).toBeTruthy()
      }
    })

    /**
     * White numerals are keyed on ref length, not on the network alone,
     * because a long interstate ref falls through to the white plaque — and
     * white-on-white is invisible. The cutoff has to match the art that ships.
     */
    test('white lettering stops where the interstate art stops', () => {
      const layer = shieldLayer()
      const [, condition] = layer.paint!['text-color'] as any[]
      const cutoff = condition[2][2]
      expect(sprite[`us-interstate-${cutoff}`], `us-interstate-${cutoff}`).toBeTruthy()
      expect(sprite[`us-interstate-${cutoff + 1}`]).toBeUndefined()
    })

    /** Shields are colour art; tinting them would flatten the interstate to one hue. */
    test('shield art is not SDF', () => {
      for (const name of ['us-interstate-2', 'us-highway-2', 'default-3', 'motorway-exit-2']) {
        expect(sprite[name]?.sdf, name).toBe(false)
      }
    })

    /**
     * The night map draws a second cut of the art rather than tinting the
     * first — the markers are full-colour rasters, so there is nothing to
     * tint. Regenerating the spec has already dropped this once, putting white
     * plaques back over the dark basemap.
     */
    test('the night map names its own cut of every marker', () => {
      // Every `concat` under `icon-image`, whichever layer builds the name.
      const suffixes = (theme: 'light' | 'dark') => {
        const found: unknown[] = []
        const walk = (node: any) => {
          if (!Array.isArray(node)) return
          if (node[0] === 'concat') found.push(node.at(-1))
          node.forEach(walk)
        }
        for (const id of ['Highway shield', 'Highway junction']) {
          const layer = buildMapStyle({ ...opts, theme }).layers.find(l => l.id === id)! as any
          walk(layer.layout['icon-image'])
        }
        return found
      }
      expect(suffixes('light').length).toBeGreaterThanOrEqual(3)
      expect(new Set(suffixes('light'))).toEqual(new Set(['']))
      expect(new Set(suffixes('dark'))).toEqual(new Set(['-dark']))

      const networks = ['us-interstate', 'us-highway', 'us-state', 'default', 'motorway-exit']
      const marks = Object.keys(sprite).filter(name =>
        networks.some(n => new RegExp(`^${n}-\\d$`).test(name)),
      )
      expect(marks.length).toBeGreaterThan(0)
      for (const name of marks) expect(sprite[`${name}-dark`], `${name}-dark`).toBeTruthy()
    })

    /**
     * Markers thin out with zoom: every numbered road at street level, only the
     * motorways at country level, where neither the road nor the marker has the
     * room. Exit numbers belong to `Highway junction` and would draw twice.
     */
    test('only the biggest roads carry a marker when zoomed out', () => {
      const filter = featureFilter((shieldLayer() as any).filter, 'Highway shield.filter')
      const draws = (zoom: number, properties: Record<string, unknown>) =>
        filter.filter({ zoom } as any, { properties: { ref: 'I 95', ref_length: 4, ...properties }, type: 2 } as any, {} as any)

      expect(draws(6, { class: 'motorway' })).toBe(true)
      expect(draws(6, { class: 'primary' })).toBe(false)
      expect(draws(12, { class: 'primary' })).toBe(true)
      expect(draws(12, { class: 'service' })).toBe(false)
      expect(draws(12, { class: 'motorway', subclass: 'junction' })).toBe(false)
    })
  })
})

/**
 * The second POI treatment: a tinted glyph on a halo, no disc, transcribed
 * from MapTiler Streets v4. Their v4 tiles split POIs across `poi_food`,
 * `poi_shopping`, … source-layers our OpenMapTiles basemap does not carry, so
 * what ports is the treatment, applied to the family layers we already derive
 * from v2.
 */
describe('POI importance', () => {
  const poi = (spec.layers as any[]).find(l => l.id === 'POI')
  const filter = featureFilter(poi.filter, 'POI.filter')
  const shows = (zoom: number, properties: Record<string, unknown>) =>
    filter.filter({ zoom } as any, { type: 1, properties: { name: 'X', ...properties } } as any, {} as any)
  const sortKey = expression.createExpression(poi.layout['symbol-sort-key'], latest.layout_symbol['symbol-sort-key'] as any)
  const order = (properties: Record<string, unknown>) =>
    (sortKey as any).value.evaluate({ zoom: 14 }, { properties })

  test('a landmark shows before z14, a minor place does not', () => {
    expect(shows(12, { class: 'museum', importance: 55, rank: 1 })).toBe(true)
    expect(shows(12, { class: 'museum', importance: 45, rank: 1 })).toBe(false)
    expect(shows(13, { class: 'museum', importance: 45, rank: 1 })).toBe(true)
    expect(shows(13, { class: 'cafe', importance: 10, rank: 1 })).toBe(false)
  })

  test('importance gets a place through a crowded cell', () => {
    expect(shows(14, { class: 'cafe', importance: 10, rank: 6 })).toBe(false)
    expect(shows(14, { class: 'hospital', importance: 40, rank: 6 })).toBe(true)
  })

  test('the top of each cell still shows where nothing scores high', () => {
    expect(shows(14, { class: 'cafe', importance: 2, rank: 1 })).toBe(true)
  })

  test("importance overrides a family's late minzoom, rank does not", () => {
    expect(shows(14, { class: 'town_hall', importance: 46, rank: 3 })).toBe(true)
    expect(shows(14, { class: 'town_hall', importance: 10, rank: 1 })).toBe(false)
    expect(shows(16, { class: 'town_hall', importance: 10, rank: 1 })).toBe(true)
  })

  test('an early landmark keeps its badge', () => {
    const opacity = expression.createExpression(poi.paint['icon-opacity'], latest.paint_symbol['icon-opacity'] as any)
    expect((opacity as any).value.evaluate({ zoom: 14 }, { properties: { class: 'town_hall', importance: 46 } })).toBe(1)
  })

  test('places the more important POI first, across families', () => {
    expect(order({ class: 'museum', importance: 50, rank: 3 })).toBeLessThan(order({ class: 'hospital', importance: 30, rank: 1 }))
    expect(order({ class: 'parking', rank: 1 })).toBeLessThan(order({ class: 'parking', rank: 2 }))
  })
})

describe('glyph-only POI style', () => {
  const badge = buildLayers({ flavor: 'dark' }) as any[]
  const glyph = buildLayers({ flavor: 'dark', poiStyle: 'glyph' }) as any[]
  const glyphLight = buildLayers({ flavor: 'light', poiStyle: 'glyph' }) as any[]
  const poiIds = spec.layers
    .filter((l: any) => l['source-layer'] === 'poi' && l.type === 'symbol')
    .map((l: any) => l.id)

  test('every POI layer survives the swap', () => {
    for (const id of poiIds) expect(glyph.some(l => l.id === id), id).toBe(true)
  })

  test('draw order is untouched', () => {
    expect(glyph.map(l => l.id)).toEqual(badge.map(l => l.id))
  })

  test.each(poiIds)('%s is a haloed glyph, not a plate', id => {
    const l = glyph.find(x => x.id === id)
    expect(l.paint['icon-halo-width']).toBe(3.5)
    // The badge treatment composites its own image and tints nothing at draw
    // time; this one is a plain sprite glyph the layer tints, in the same
    // colour as its label.
    expect(l.paint['icon-color']).toEqual(l.paint['text-color'])
    expect(JSON.stringify(l.layout['icon-image'])).not.toContain('poi|')
  })

  /**
   * The whole point of a second treatment is that it is MapTiler's palette,
   * not ours — so it must not resolve to the category colours the badge uses.
   */
  test('it uses the v4 family palette, not the app categories', () => {
    const color = JSON.stringify(glyph.find(l => l.id === 'POI').paint['icon-color'])
    expect(color).toContain(darkTokens.poi_v4_food)
    expect(color).not.toContain(darkTokens.poi_ink_food_and_drink)
  })

  test('light and dark differ, in both ink and halo', () => {
    for (const id of poiIds) {
      const d = glyph.find(x => x.id === id)
      const l = glyphLight.find(x => x.id === id)
      expect(d.paint['icon-color'], id).not.toBe(l.paint['icon-color'])
    }
    expect(lightTokens.poi_v4_halo).toBe('hsl(0, 0%, 100%)')
    expect(darkTokens.poi_v4_halo).toBe('hsl(0, 0%, 0%)')
  })

  /**
   * With no disc underneath, a culled glyph leaves nothing behind — so this
   * treatment can let the collision system place icons normally, where the
   * badge treatment has to force them.
   */
  test('collision is left to the engine', () => {
    for (const id of poiIds) {
      const l = glyph.find(x => x.id === id)
      expect(l.layout['icon-allow-overlap'], id).toBe(false)
      expect(l.layout['icon-ignore-placement'], id).toBe(false)
    }
  })

  test('the dot fallback exists, and is a dot rather than Maki\'s disc', () => {
    const sprite = JSON.parse(readFileSync(resolvePath(__dirname, '../../../public/sprites/parchment.json'), 'utf8'))
    expect(sprite.dot).toBeTruthy()
    // Aliasing `dot` to `circle` would give them identical boxes.
    expect(sprite.dot.x === sprite.circle?.x && sprite.dot.y === sprite.circle?.y).toBe(false)
  })
})

describe('assembled styles', () => {
  const cases: Array<[string, () => any]> = [
    ['light', () => buildMapStyle({ ...opts, theme: 'light' })],
    ['dark', () => buildMapStyle({ ...opts, theme: 'dark' })],
    ['hybrid', () => buildSatelliteStyle({ ...opts, theme: 'dark', hybrid: true, imagery: [] })],
    ['satellite', () => buildSatelliteStyle({ ...opts, theme: 'dark', hybrid: false, imagery: [] })],
    ['light glyph POIs', () => buildMapStyle({ ...opts, theme: 'light', poiStyle: 'glyph' })],
    ['dark glyph POIs', () => buildMapStyle({ ...opts, theme: 'dark', poiStyle: 'glyph' })],
    ['light HD roads', () => buildMapStyle({ ...opts, theme: 'light', hdRoads: true })],
    ['dark HD roads', () => buildMapStyle({ ...opts, theme: 'dark', hdRoads: true })],
  ]

  registerForkSpec()

  test.each(cases)('%s validates against the MapLibre style spec', (_name, make) => {
    expect(validateStyleMin(make()).map(e => e.message)).toEqual([])
  })

  test.each(['light', 'dark'] as const)('%s POI dots take the dot tint of their category', theme => {
    const food = '#FF9933'
    const style = buildMapStyle({ ...opts, theme, categoryColors: { food_and_drink: food } })
    const dots: any = style.layers.find(l => l.id === 'POI dots')
    const tint = getCustomColorTint(food, 'dot', theme === 'dark')!
    const strings = collectStrings(dots.paint)
    expect(strings).toContain(tint.foreground)
    expect(strings).toContain(tint.background)
  })

  test.each(cases)('%s draws POI dots beneath every badge', (_name, make) => {
    const ids = make().layers.map((l: any) => l.id)
    if (!ids.includes('Public')) return
    expect(ids.indexOf('POI dots')).toBe(ids.indexOf('Public') - 1)
  })

  test.each(cases)('%s leaves no unresolved token behind', (_name, make) => {
    const stray = collectStrings(make().layers).filter(s => /^@/.test(s))
    expect(stray).toEqual([])
  })

  /**
   * 3D buildings come from Barrelman, not from the basemap.
   *
   * OpenStreetMap maps a detailed building twice — an outline over the whole
   * footprint and `building:part` polygons inside it holding the real heights —
   * and OpenMapTiles marks the outline `hide_3d` so a 3D map can drop it. A
   * stock build carries no such field, so the filter MapTiler wrote (and which
   * is still here) had nothing to bite on and every part-mapped building drew
   * twice, z-fighting, one at the outline's default height and one at the
   * part's own.
   */
  describe('3D building source', () => {
    // The switch is made only once the source is known to answer; these build
    // the migrated style directly. `falls back` below covers the other side.
    beforeEach(() => setBarrelmanBuildingsReady(true))
    afterEach(() => setBarrelmanBuildingsReady(null))

    const extrusions = (flavor: 'light' | 'dark' = 'dark') =>
      (buildLayers({ flavor }) as any[]).filter(l => l.type === 'fill-extrusion' && l.source !== INDOOR_SOURCE)

    /**
     * Barrelman has to have the source created before it serves it, and a style
     * pointed at one that 404s draws no buildings at all — worse than the fault
     * it fixes, since a doubled building is at least a building. So the basemap
     * is what the style starts on, and the probe in `barrelman-buildings.ts`
     * moves it over.
     */
    test('falls back to the basemap until the source is known to answer', () => {
      setBarrelmanBuildingsReady(null)
      for (const l of extrusions()) {
        expect(l.source, l.id).toBe(SOURCE)
        expect(l['source-layer'], l.id).toBe('building')
      }
      // Nor is there a second colour to read without the source that carries it.
      for (const l of extrusions()) expect(l.paint, l.id).not.toHaveProperty('fill-extrusion-roof-color')
    })

    test('the extrusion reads Barrelman, and the flat fill still reads the basemap', () => {
      for (const l of extrusions()) {
        expect(l.source, l.id).toBe(DETAIL_SOURCE)
        expect(l['source-layer'], l.id).toBe(BUILDING_3D_TILES)
      }
      // The flat footprint is left alone: an outline and a part painted the same
      // flat colour on top of each other are indistinguishable from one shape.
      const flat = (buildLayers({ flavor: 'dark' }) as any[]).find(l => l.id === 'Building')
      expect(flat.source).toBe(SOURCE)
      expect(flat['source-layer']).toBe('building')
    })

    test('the source it reads is declared, and is the shared detail bundle', () => {
      const style = buildMapStyle({ ...opts, theme: 'dark' })
      expect(style.sources[DETAIL_SOURCE]).toBeTruthy()
      // One request carries buildings alongside parking, trees and cycling —
      // the tile is addressed by the bundle's name, not the building layer's.
      expect((style.sources[DETAIL_SOURCE] as any).tiles[0]).toContain(DETAIL_TILES)
    })

    test('the outline filter is still there, to bite on the flag Barrelman adds', () => {
      for (const l of extrusions()) expect(l.filter, l.id).toEqual(['!has', 'hide_3d'])
    })

    test('the roof takes roof_colour, falling back to the walls rather than to bare', () => {
      const [buildings] = extrusions()
      const wall = JSON.stringify(buildings.paint['fill-extrusion-color'])
      const top = JSON.stringify(buildings.paint['fill-extrusion-roof-color'])
      expect(wall).not.toContain('roof_colour')
      // A building recording only `building:colour` wears it on the roof too,
      // rather than banding at the roofline against an untinted top.
      expect(top).toContain('"coalesce",["get","roof_colour"],["get","colour"]')
    })

    test('the buildings take part in the shading, with a facade by kind', () => {
      const [buildings] = extrusions()
      expect(buildings.paint['fill-extrusion-cast-shadows']).toBe(true)
      expect(JSON.stringify(buildings.paint['fill-extrusion-facade-style'])).toContain('"kind"')
      expect(JSON.stringify(buildings.paint['fill-extrusion-facade-seed'])).toContain('group_id')
    })

    test('the roofline stand-in follows the extrusion, source and filter both', () => {
      // It traces what is extruded. Left on the basemap it would outline the
      // hidden outlines — an edge around nothing — and miss the parts.
      const edge = (buildLayers({ flavor: 'dark' }) as any[])
        .find(l => l.id === BUILDING_ROOF_EDGE_LAYER)
      expect(edge.source).toBe(DETAIL_SOURCE)
      expect(edge['source-layer']).toBe(BUILDING_3D_TILES)
      expect(edge.filter).toEqual(['!has', 'hide_3d'])
    })

    test('trees still stand above the buildings', () => {
      const ids = (buildLayers({ flavor: 'dark' }) as any[]).map(l => l.id)
      expect(ids.indexOf('Trees')).toBeGreaterThan(ids.indexOf(extrusions()[0].id))
    })
  })

  /**
   * Buildings take their colour from the tile's own `building:colour` where OSM
   * has one, blended toward the flavor's anchor. Most buildings in a well-mapped
   * city carry one, so this drives the look of the whole 3D layer — and the
   * values are untrusted OSM strings, so the fallback path matters as much as
   * the happy one.
   */
  describe('building colour', () => {
    const evaluate = (flavor: 'light' | 'dark', properties: Record<string, unknown>, id?: number) => {
      const layer = (buildLayers({ flavor }) as any[]).find(l => l.id === layerGroups.building3d)
      const parsed = expression.createPropertyExpression(
        layer.paint['fill-extrusion-color'],
        `${layer.id}.paint.fill-extrusion-color`,
        (latest as any)['paint_fill-extrusion']['fill-extrusion-color'],
      )
      expect(parsed.result).toBe('success')
      const c = (parsed as any).value.evaluate({ zoom: 16 }, { properties, id })
      return [c.r, c.g, c.b].map(v => Math.round(v * 255))
    }

    /** An unpainted building whose id lands on the flavor's own colour rather than a cast. */
    const plain = (flavor: 'light' | 'dark') => evaluate(flavor, {}, BUILDING_PASTELS[flavor].length * 10)

    const luma = ([r, g, b]: number[]) => 0.2126 * r + 0.7152 * g + 0.0722 * b
    /** How colourful, in channel units — 0 for any grey, 255 for a pure hue. */
    const chroma = (c: number[]) => Math.max(...c) - Math.min(...c)
    /** Hue in degrees, and how far two of them are apart around the circle. */
    const hue = ([r, g, b]: number[]) => {
      const mx = Math.max(r, g, b)
      const d = mx - Math.min(r, g, b)
      if (!d) return 0
      const h = mx === r ? (g - b) / d + (g < b ? 6 : 0) : mx === g ? (b - r) / d + 2 : (r - g) / d + 4
      return ((h * 60) % 360 + 360) % 360
    }
    const hueGap = (a: number, b: number) => {
      const d = Math.abs(a - b) % 360
      return d > 180 ? 360 - d : d
    }

    test.each(['light', 'dark'] as const)('%s: a painted building takes its hue', flavor => {
      const plain = evaluate(flavor, {})
      const red = evaluate(flavor, { colour: '#ff0000' })
      expect(red).not.toEqual(plain)
      expect(red[0] - red[2]).toBeGreaterThan(plain[0] - plain[2])
    })

    /**
     * The whole point of subtracting the tile colour's luminance: a grey of any
     * lightness contributes no hue, so it cannot punch a hole in the map. 155
     * buildings in a 7x7 z14 grid over Manhattan are tagged literally `black`
     * and 52 `white`, so this is the common case, not a contrived one.
     */
    test.each(['light', 'dark'] as const)('%s: greys render as plain buildings', flavor => {
      for (const colour of ['black', 'white', '#808080', 'lightgray']) {
        expect(evaluate(flavor, { colour }), colour).toEqual(plain(flavor))
      }
    })

    test('unpainted buildings take a daylight cast by id, and none at night', () => {
      const n = BUILDING_PASTELS.light.length + 1
      const casts = new Set([...Array(n).keys()].map(i => evaluate('light', {}, i * 10 + 1).join()))
      expect(casts.size).toBe(n)
      expect(evaluate('light', {}, (n + 1) * 10 + 4)).toEqual(evaluate('light', {}, 10 + 1))
      expect(evaluate('dark', {}, 0)).toEqual(evaluate('dark', {}, 3))
    })

    test('every part of a building shares its outline\'s cast', () => {
      const outline = evaluate('light', {}, 41)
      expect(evaluate('light', { group_id: 41 }, 7)).toEqual(outline)
      expect(evaluate('light', { group_id: 41 }, 23)).toEqual(outline)
    })

    test('an unparseable colour renders plain rather than black', () => {
      // `to-color` yields black instead of throwing, which the luminance
      // subtraction then treats as any other neutral.
      for (const colour of ['brick', 'light_grey', '#70c2dcb']) {
        expect(evaluate('light', { colour }), colour).toEqual(plain('light'))
      }
    })

    /**
     * The property the whole expression is built around, and the one it used to
     * get wrong. The tint was scaled by the tile colour's departure from its own
     * luminance in absolute channel units, which a dark colour has little of
     * however saturated it is — so a maroon facade tinted a fraction as much as
     * a scarlet one, and a bottle-green one barely at all. Normalising by the
     * tile's chroma means only hue and colourfulness survive the trip.
     *
     * Every shade here clears `CHROMA_REF`, which is where the tint reaches full
     * strength. Below it the tint deliberately fades out — a colour with little
     * chroma left to measure is a grey with a cast, and the map would rather
     * under-tint one of those than punch a hole for every facade tagged `black`.
     *
     * Hue and colourfulness are what must not vary; the *value* deliberately
     * does, by `VALUE_PULL`. Brown is dark orange, and a tint that carried only
     * hue drew a street of brick as tan. So a maroon and a scarlet facade wear
     * the same colour at different lightnesses, and the bug this test was
     * written for — maroon barely tinting at all — is still caught.
     */
    test.each(['light', 'dark'] as const)('%s: the same hue tints alike at any lightness', flavor => {
      for (const shades of [
        ['#800000', '#b00000', '#ff0000'],
        ['#005500', '#00aa00', '#00ff00'],
        ['#000080', '#0000c0', '#0000ff'],
      ]) {
        const drawn = shades.map(colour => evaluate(flavor, { colour }))
        const [first, ...rest] = drawn
        for (const other of rest) {
          expect(hueGap(hue(other), hue(first)), shades.join(' ')).toBeLessThan(4)
          expect(Math.abs(chroma(other) - chroma(first)), shades.join(' ')).toBeLessThan(6)
        }
        // Darker paint really does draw a darker building, in order.
        const value = (c: number[]) => (c[0] + c[1] + c[2]) / 3
        expect(value(drawn[0]), shades.join(' ')).toBeLessThan(value(drawn[2]))
      }
    })

    /**
     * The other half of that failure: subtracting a *luminance*-weighted mean
     * leaves a direction that is not isotropic, because blue carries 0.07 of the
     * luminance and red and green carry the rest. Any blue content swung the
     * blue channel hard while red and green movements damped out, so the palette
     * collapsed onto the blue-yellow axis — on the night flavor, whose anchor is
     * itself a saturated blue-grey, a dark red facade came out blue.
     */
    test.each(['light', 'dark'] as const)('%s: a facade keeps its own hue', flavor => {
      const wheel = [
        '#ff0000', '#ff8c00', '#ffff00', '#556b2f', '#00ff00', '#008080',
        '#0000ff', '#4b0082', '#800080', '#8b4513', '#ffc0cb',
        // Dark and muted paint, which is what a real facade usually is, and
        // what the luminance-weighted version turned blue.
        '#4b0000', '#004d00', '#000080', '#cdaa7d',
      ]
      for (const colour of wheel) {
        const tile = [1, 3, 5].map(i => parseInt(colour.slice(i, i + 2), 16))
        expect(hueGap(hue(evaluate(flavor, { colour })), hue(tile)), colour).toBeLessThan(4)
      }
    })

    /**
     * A hint of the colour, never the colour. The hue is carried faithfully, so
     * the only thing keeping a red-painted building from being red is how far
     * the tint is allowed to travel — and on the night flavor it may travel in
     * both directions, where daylight can only darken. Bounded against the
     * flavor's own colour cast rather than an absolute, since "subtle" means
     * subtle next to the map it sits on.
     */
    test.each(['light', 'dark'] as const)('%s: a tint stays a hint of the paint', flavor => {
      const plain = chroma(evaluate(flavor, {}))
      for (const colour of ['#ff0000', '#00ff00', '#0000ff', '#ffff00']) {
        const tinted = chroma(evaluate(flavor, { colour }))
        expect(tinted, colour).toBeLessThan(70)
        // And it never reads as more colourful than the tile it came from.
        expect(tinted, colour).toBeLessThan(chroma([1, 3, 5].map(i => parseInt(colour.slice(i, i + 2), 16))))
      }
      expect(plain).toBeLessThan(70)
    })
  })

  test('every filter compiles and evaluates', () => {
    for (const l of buildLayers({ flavor: 'dark' }) as any[]) {
      if (!l.filter) continue
      const f = featureFilter(l.filter, `${l.id}.filter`)
      const run = () => f.filter({ zoom: 15 } as any, { type: 1, properties: {} } as any, {} as any)
      expect(run, l.id).not.toThrow()
    }
  })

  test('a live category palette overrides the fallback tints', () => {
    const style = buildMapStyle({
      ...opts,
      theme: 'light',
      categoryColors: { food_and_drink: '#123456' },
    })
    // Through the tint, which is what the badge is drawn from: the same hue at
    // the icon-tile's lightness rather than the raw colour, so a badge on the
    // map and the icon in a place's header cannot come out different.
    const json = JSON.stringify(style.layers)
    expect(json).toContain(getCustomColorTint('#123456', 'solid', false)!.foreground)
    expect(json).toContain(getCustomColorTint('#123456', 'solid', false)!.background)
  })

  /**
   * The camera can now tilt to 85, where the horizon comes into view. Left
   * unspecified MapLibre's sky is fully transparent, so a steep view would end
   * in whatever is behind the canvas rather than in anything map-like.
   */
  test('both flavors define a sky for the raised pitch to look into', () => {
    expect(MAX_PITCH).toBe(85)
    for (const theme of ['light', 'dark'] as const) {
      const sky = (buildMapStyle({ ...opts, theme }) as any).sky
      expect(sky, theme).toBeTruthy()
      expect(sky['sky-color'], theme).toBeTruthy()
      // The haze on the far ground, which is what stops the last tiles ending
      // on a hard line.
      expect(sky['fog-color'], theme).toBeTruthy()
    }
    // The imagery basemap is daylight photography whatever the app theme is.
    expect((buildSatelliteStyle({ ...opts, theme: 'dark', imagery: [] }) as any).sky).toEqual(
      (buildMapStyle({ ...opts, theme: 'light' }) as any).sky,
    )
  })

  /**
   * Parking and trees are ours rather than MapTiler's, and come from their own
   * Barrelman sources — OpenMapTiles carries neither. See `detail-layers.ts`.
   */
  describe('map detail', () => {
    const style = buildMapStyle({ ...opts, theme: 'light' })
    const at = (id: string) => style.layers.findIndex(l => l.id === id)

    test('the detail overlays share one source, separate from the basemap', () => {
      // Five sources became one bundle: a map view is thirty to sixty tiles
      // per source, so each extra source was another full viewport of
      // requests. They still arrive as their own layers.
      expect(Object.keys(style.sources)).toContain(DETAIL_SOURCE)
      expect(Object.keys(style.sources)).not.toContain('parking')
      expect(Object.keys(style.sources)).not.toContain('trees')
      for (const id of ['Parking', 'Parking outline', 'Trees']) expect(at(id)).toBeGreaterThan(-1)
      for (const id of ['Parking', 'Trees']) {
        expect((style.layers.find(l => l.id === id) as any).source).toBe(DETAIL_SOURCE)
      }
    })

    /**
     * Street furniture is minzoom 17 upstream and the bundle is read at z≤16,
     * so it cannot join — folding it in would take benches off the map.
     */
    test('street furniture stays its own source', () => {
      expect(Object.keys(style.sources)).toContain('furniture')
      const furniture = style.layers.find(l => l.id === 'Street furniture') as any
      expect(furniture.source).toBe('furniture')
    })

    /**
     * Stopping at 16 is what keeps buildings on the map above it — the tile
     * over-zooms the way the basemap over-zooms from 14. Running to 17 would
     * ask for a tile buildings_3d no longer answers at.
     */
    test('the bundle stops at 16 so its members over-zoom rather than vanish', () => {
      const src = style.sources[DETAIL_SOURCE] as any
      expect(src.minzoom).toBe(9)
      expect(src.maxzoom).toBe(16)
    })

    test('parking is the lowest paving on the street', () => {
      // Under the pedestrian block, and so under the roads too: a path
      // crossing a lot is drawn over it, not scored through it.
      expect(at('Parking')).toBeLessThan(at('Pedestrian area outline'))
      expect(at('Parking outline')).toBeLessThan(at('Pedestrian area outline'))
      expect(at('Parking')).toBeLessThan(at('Parking outline'))
    })

    test('multi-storey and underground parking are not painted as ground', () => {
      // The first is a building the basemap already draws; the second is not
      // visible from above. Either one drawn flat puts a slab over a tower.
      const layer = style.layers.find(l => l.id === 'Parking')! as any
      const filter = featureFilter(layer.filter as any, 'Parking.filter')
      const evaluate = (parking: string) =>
        filter.filter({ zoom: 16 } as any, { properties: { parking }, type: 3 } as any, {} as any)
      expect(evaluate('surface')).toBe(true)
      expect(evaluate('multi-storey')).toBe(false)
      expect(evaluate('underground')).toBe(false)
    })

    /**
     * Coaster tracks are ours too. A track crosses over the paths and the
     * elevated roads, so it draws above them, and a station roof covers it,
     * so it draws under the buildings — and so under every label.
     */
    describe('coaster tracks', () => {
      const ids = ['Coaster track casing', 'Coaster track']

      test('come from the detail bundle, from z14', () => {
        for (const id of ids) {
          const layer = style.layers.find(l => l.id === id) as any
          expect(layer, id).toBeTruthy()
          expect(layer.type).toBe('line')
          expect(layer.source).toBe(DETAIL_SOURCE)
          expect(layer['source-layer']).toBe(COASTER_TRACK_TILES)
          expect(layer.minzoom).toBe(14)
        }
      })

      test('draw over the paths and elevated roads, under the buildings and labels', () => {
        const firstBuilding = style.layers.findIndex(l => (l as any)['source-layer'] === 'building')
        const firstLabel = style.layers.findIndex(l => l.type === 'symbol' && !!(l.layout as any)?.['text-field'])
        expect(at('Coaster track casing')).toBeLessThan(at('Coaster track'))
        expect(at('Coaster track casing')).toBeGreaterThan(at('Path bridge'))
        expect(at('Coaster track casing')).toBeGreaterThan(at('Highway bridge'))
        expect(at('Coaster track')).toBeLessThan(firstBuilding)
        expect(at('Coaster track')).toBeLessThan(firstLabel)
      })

      const colour = (flavor: 'light' | 'dark', properties: Record<string, unknown>) => {
        const layer = (buildLayers({ flavor }) as any[]).find(l => l.id === 'Coaster track')
        const parsed = expression.createPropertyExpression(
          layer.paint['line-color'],
          'Coaster track.paint.line-color',
          (latest as any).paint_line['line-color'],
        )
        expect(parsed.result).toBe('success')
        const c = (parsed as any).value.evaluate({ zoom: 16 }, { properties })
        return [c.r, c.g, c.b].map(v => Math.round(v * 255))
      }

      test.each(['light', 'dark'] as const)('%s: a coloured track keeps its hue, softened toward steel', flavor => {
        const steel = colour(flavor, {})
        const [r, g, b] = colour(flavor, { colour: 'red' })
        expect(r).toBeGreaterThan(g + 60)
        expect(r).toBeGreaterThan(b + 60)
        // Not the brochure red either.
        expect(r).toBeLessThan(255)
        expect([r, g, b]).not.toEqual(steel)
      })

      test.each(['light', 'dark'] as const)('%s: a colour that will not parse falls back to steel', flavor => {
        const steel = colour(flavor, {})
        expect(colour(flavor, { colour: 'rusty' })).toEqual(steel)
        expect(colour(flavor, { colour: '' })).toEqual(steel)
      })

      test('steel differs between the flavors', () => {
        expect(colour('light', {})).not.toEqual(colour('dark', {}))
      })

      test('a stretch on a higher layer sorts above a lower one', () => {
        const layer = style.layers.find(l => l.id === 'Coaster track') as any
        const parsed = expression.createPropertyExpression(
          layer.layout['line-sort-key'],
          'Coaster track.layout.line-sort-key',
          (latest as any).layout_line['line-sort-key'],
        )
        expect(parsed.result).toBe('success')
        const key = (properties: Record<string, unknown>) =>
          (parsed as any).value.evaluate({ zoom: 16 }, { properties })
        expect(key({ layer: 3 })).toBeGreaterThan(key({ layer: 1 }))
        expect(key({})).toBe(0)
      })
    })

    describe('monorails', () => {
      const ids = [MONORAIL_CASING_LAYER, MONORAIL_LAYER]
      const elevated = { class: 'transit', subclass: 'monorail', brunnel: 'bridge', layer: 2 }

      const paint = (flavor: 'light' | 'dark', id: string, prop: string, zoom = 16, properties: Record<string, unknown> = elevated) => {
        const layer = (buildLayers({ flavor }) as any[]).find(l => l.id === id)
        // The spec's rail layers still use legacy `stops` functions.
        return expression
          .normalizePropertyExpression(layer.paint[prop], `${id}.paint.${prop}`, (latest as any).paint_line[prop])
          .evaluate({ zoom } as any, { properties } as any)
      }
      const lightness = (c: any) => (Math.max(c.r, c.g, c.b) + Math.min(c.r, c.g, c.b)) / 2
      const matches = (layer: any, properties: Record<string, unknown>) =>
        featureFilter(layer.filter as any, `${layer.id}.filter`)
          .filter({ zoom: 16 } as any, { properties, type: 2 } as any, {} as any)

      test('read the basemap\'s transportation layer from z14', () => {
        for (const id of ids) {
          const layer = style.layers.find(l => l.id === id) as any
          expect(layer, id).toBeTruthy()
          expect(layer.type).toBe('line')
          expect(layer.source).toBe(SOURCE)
          expect(layer['source-layer']).toBe('transportation')
          expect(layer.minzoom).toBe(14)
        }
      })

      test('take monorails and no other transit line', () => {
        const layer = style.layers.find(l => l.id === MONORAIL_LAYER)
        expect(matches(layer, elevated)).toBe(true)
        expect(matches(layer, { class: 'transit', subclass: 'monorail' })).toBe(true)
        for (const subclass of ['light_rail', 'tram', 'subway']) {
          expect(matches(layer, { class: 'transit', subclass }), subclass).toBe(false)
        }
        expect(matches(layer, { class: 'rail', subclass: 'rail' })).toBe(false)
      })

      test('are drawn by these two layers alone', () => {
        const drawing = style.layers
          .filter(l => (l as any)['source-layer'] === 'transportation' && l.type === 'line')
          .filter(l => matches(l, elevated))
          .map(l => l.id)
        expect(drawing.sort()).toEqual([...ids].sort())
      })

      test('draw over every road and bridge deck, under the buildings and labels', () => {
        const firstBuilding = style.layers.findIndex(l => (l as any)['source-layer'] === 'building')
        const firstLabel = style.layers.findIndex(l => l.type === 'symbol' && !!(l.layout as any)?.['text-field'])
        expect(at(MONORAIL_CASING_LAYER)).toBeLessThan(at(MONORAIL_LAYER))
        for (const id of ['Highway bridge', 'Major road bridge', 'Minor road bridge', 'Path bridge', 'Major rail bridge']) {
          expect(at(MONORAIL_CASING_LAYER), id).toBeGreaterThan(at(id))
        }
        expect(at(MONORAIL_LAYER)).toBeLessThan(firstBuilding)
        expect(at(MONORAIL_LAYER)).toBeLessThan(firstLabel)
      })

      test.each(['light', 'dark'] as const)('%s: a pale beam over a darker casing', flavor => {
        const beam = paint(flavor, MONORAIL_LAYER, 'line-color')
        const casing = paint(flavor, MONORAIL_CASING_LAYER, 'line-color')
        expect(lightness(beam)).toBeGreaterThan(lightness(casing) + 0.2)
        expect(paint(flavor, MONORAIL_CASING_LAYER, 'line-width')).toBeGreaterThan(
          paint(flavor, MONORAIL_LAYER, 'line-width'),
        )
      })

      test('each flavor has its own concrete', () => {
        expect(paint('light', MONORAIL_LAYER, 'line-color')).not.toEqual(paint('dark', MONORAIL_LAYER, 'line-color'))
        expect(paint('light', MONORAIL_CASING_LAYER, 'line-color')).not.toEqual(
          paint('dark', MONORAIL_CASING_LAYER, 'line-color'),
        )
      })

      test.each(['light', 'dark'] as const)('%s: reads apart from heavy rail and coaster track', flavor => {
        const beamColor = paint(flavor, MONORAIL_LAYER, 'line-color')
        const beamWidth = paint(flavor, MONORAIL_LAYER, 'line-width')
        const rail = { class: 'rail', subclass: 'rail' }
        expect(beamColor).not.toEqual(paint(flavor, 'Major rail', 'line-color', 16, rail))
        expect(beamColor).not.toEqual(paint(flavor, 'Coaster track', 'line-color', 16, {}))
        expect(beamWidth).toBeGreaterThan(paint(flavor, 'Major rail', 'line-width', 16, rail))
        expect(beamWidth).toBeGreaterThan(paint(flavor, 'Coaster track', 'line-width', 16, {}))
      })

      test('yards and tunnels recede', () => {
        const opacity = (properties: Record<string, unknown>) =>
          paint('light', MONORAIL_LAYER, 'line-opacity', 16, properties)
        expect(opacity(elevated)).toBe(1)
        expect(opacity({ ...elevated, service: 'yard' })).toBeLessThan(1)
        expect(opacity({ class: 'transit', subclass: 'monorail', brunnel: 'tunnel' })).toBeLessThan(1)
      })
    })

    test('trees stand above the buildings, where the models have to sit', () => {
      const lastBuilding = style.layers.map(l => (l as any)['source-layer']).lastIndexOf('building')
      expect(at('Trees')).toBeGreaterThan(lastBuilding)
    })

    /**
     * The 3D form reads its instances out of the same tiles the flat form
     * draws, so hiding the circles with `visibility` would stop the source
     * loading and leave the models with nothing to place.
     */
    test('the flat tree form can be muted without unloading its source', () => {
      const trees = style.layers.find(l => l.id === 'Trees')!
      expect(trees.layout?.visibility).toBeUndefined()
      expect(trees.paint!['circle-opacity']).toEqual(TREE_OPACITY)
    })
  })

  test('hybrid keeps only labels over the imagery', () => {
    const imagery = [{ id: 'photo', kind: 'raster' as const, source: { type: 'raster' as const, tiles: ['https://photo/{z}/{x}/{y}'] } }]
    const style = buildSatelliteStyle({ ...opts, theme: 'dark', hybrid: true, imagery })
    const ids = style.layers.map(l => l.id)
    expect(ids.slice(0, 2)).toEqual(['Satellite ground', 'imagery:photo'])
    expect(style.layers.filter(l => l.type === 'line')).toEqual([])
    expect(style.layers.filter(l => l.type === 'symbol').length).toBeGreaterThan(5)
    expect(ids).not.toContain('Background')
    expect(style.sources[DETAIL_SOURCE]).toBeUndefined()
  })

  test.each([true, false])('missing imagery shows dark ground, whatever the theme (hybrid %s)', hybrid => {
    const style = buildSatelliteStyle({ ...opts, theme: 'light', hybrid, imagery: [] })
    expect(style.layers[0]).toMatchObject({ type: 'background', paint: { 'background-color': '#1c1d1b' } })
  })

  test('hybrid over a 3D mesh reads the bridge decks without drawing them', () => {
    const style = buildSatelliteStyle({ ...opts, theme: 'dark', hybrid: true, imagery: [], deckSource: true, decks: true })
    expect((style.sources[DETAIL_SOURCE] as any).tiles[0]).toContain('&decks=1')
    expect(style.layers.filter(l => (l as any).source === DETAIL_SOURCE).map(l => (l as any).paint)).toEqual([{ 'circle-opacity': 0, 'circle-radius': 1 }])
    expect(validateStyleMin(style).map(e => e.message)).toEqual([])
  })

  test('roads only draws grey roads and labels on black from one source', () => {
    const style = buildRoadsOnlyStyle({ ...opts, theme: 'light' })
    expect(validateStyleMin(style).map(e => e.message)).toEqual([])
    expect(Object.keys(style.sources)).toEqual([SOURCE])
    expect(style.layers[0]).toMatchObject({ type: 'background', paint: { 'background-color': 'hsl(0, 0%, 0%)' } })
    const ids = style.layers.map(l => l.id)
    expect(ids).toEqual(expect.arrayContaining(['Highway', 'Minor road', 'Path', 'Road labels', 'City labels']))
    expect(style.layers.every(l => ['background', 'line', 'symbol'].includes(l.type))).toBe(true)
    for (const l of style.layers.filter(l => l.type === 'line')) {
      expect((l as any).paint['line-color'], l.id).toMatch(/^hsl\(0, 0%, \d+%\)$/)
    }
  })

  test('every id the strategy toggles exists in the built style', () => {
    const ids = new Set(buildLayers({ flavor: 'light' }).map(l => l.id))
    for (const group of ['poi', 'roadLabels', 'transit', 'placeLabels'] as const) {
      expect(layerGroups[group].length, group).toBeGreaterThan(0)
      for (const id of layerGroups[group]) expect(ids, id).toContain(id)
    }
    expect(ids).toContain(layerGroups.building3d)
  })

  /**
   * The transit toggle hides stop labels the overlay is about to redraw. It
   * once matched on layer id, which caught the railway line layers instead —
   * so turning transit on wiped the rail network off the basemap.
   */
  test('the transit group is stop labels, never the rails themselves', () => {
    const toggled = layerGroups.transit.map(id => layers.find(l => l.id === id)!)
    expect(toggled.length).toBeGreaterThan(0)
    for (const layer of toggled) {
      expect(layer.type, layer.id).toBe('symbol')
      expect((layer as any)['source-layer'], layer.id).toBe('poi')
    }
    for (const layer of layers) {
      if (layer.type === 'line') expect(layerGroups.transit).not.toContain(layer.id)
    }
  })
})

describe('assets the spec depends on', () => {
  const sprite = JSON.parse(
    readFileSync(resolvePath(WEB, 'public/sprites/parchment.json'), 'utf8'),
  )

  /**
   * MapLibre concatenates a font stack into one request path, so the glyph
   * directory has to be named for the whole stack. A stack we did not
   * generate 404s and its labels never draw.
   */
  /** Font lists anywhere in a `text-font`, including inside expressions. */
  const fontLists = (() => {
    const EXPR = new Set(['match', 'case', 'step', 'literal', 'get', 'coalesce', 'concat', 'interpolate'])
    const found = new Set<string>()
    const walk = (n: any) => {
      if (!Array.isArray(n)) return
      if (n.length && n.every((x: unknown) => typeof x === 'string') && !EXPR.has(n[0])) {
        found.add(n.join(','))
        return
      }
      n.forEach(walk)
    }
    for (const l of layers) if (l.layout?.['text-font']) walk(l.layout['text-font'])
    return found
  })()

  test('every font stack has generated glyphs', () => {
    expect(fontLists.size).toBeGreaterThan(0)
    for (const stack of fontLists) {
      expect(existsSync(resolvePath(WEB, 'public/fonts', stack, '0-255.pbf')), stack).toBe(true)
    }
  })

  /**
   * MapLibre requests glyphs at `encodeURIComponent(fontstack)`, which turns a
   * multi-font stack's separator into `%2C`. Static file servers do not decode
   * that back into a directory name, so the request falls through to the SPA's
   * index.html and MapLibre parses HTML as protobuf — "Unimplemented type: 4",
   * and every label on the map silently disappears. Curling the same path with
   * a literal comma works, which is what made this look like a corrupt font.
   */
  test('no font stack names more than one font', () => {
    for (const stack of fontLists) {
      expect(stack, `"${stack}" would be requested as %2C-encoded`).not.toContain(',')
    }
  })

  /** Icon names the spec can emit, excluding data-driven class/subclass. */
  test('every literal icon the spec names exists in the sprite', () => {
    const literals = new Set<string>()
    for (const l of layers) {
      const icon = l.layout?.['icon-image']
      if (icon === undefined) continue
      if (typeof icon === 'string') literals.add(icon)
      else if (Array.isArray(icon) && icon[0] === 'concat' && typeof icon[2] === 'string') {
        // Shields: `road_` + ref_length, generated for widths 1..6. The POI
        // `concat` is data-driven and covered by its own test below.
        const prefix = icon[1]
        for (let n = 1; n <= 6; n++) literals.add(`${prefix}${icon[2]}${n}`)
      }
    }
    const missing = [...literals].filter(n => !(n in sprite))
    expect(missing).toEqual([])
  })

  /**
   * The POI icon expression walks subclass → class. Every gated subclass and
   * every OpenMapTiles class has to resolve in BOTH forms — bare for the
   * glyph-only treatment, `badge-` prefixed for the badge one — or the
   * `coalesce` falls through and the POI draws nothing at all.
   */
  test('every gated POI icon name resolves, bare and as a badge', () => {
    const poi = layers.find(l => l['source-layer'] === 'poi' && l.layout?.['icon-image'])
    expect(poi).toBeTruthy()
    const names = collectStrings(poi.layout['icon-image']).filter(
      s =>
        s !== '' &&
        s !== 'badge-' &&
        s !== 'tile-' &&
        // The name's own scaffolding: its prefix, its separators, and the
        // colour tokens `poi-badge.ts` reads back out of it.
        s !== 'poi|' &&
        s !== '|' &&
        !s.startsWith('@poi_') &&
        !['coalesce', 'image', 'match', 'concat', 'get', 'subclass', 'class', 'case'].includes(s),
    )
    expect(names.length).toBeGreaterThan(40)
    expect(names.filter(n => !(n in sprite))).toEqual([])
    expect(names.filter(n => !(`badge-${n}` in sprite))).toEqual([])
    // Transit classes are the ones drawn on a square plate, so they need the
    // second art form too — a miss there draws nothing at all.
    expect(
      TRANSIT_POI_CLASSES.filter(c => names.includes(c) && !(`tile-${c}` in sprite)),
    ).toEqual([])
  })
})

/**
 * MapLibre draws two of the projections the setting offers. These pin down
 * which two, and that the picker never offers a choice the map cannot honour.
 */
describe('projection', () => {
  test('the sphere is the only thing that is not Mercator', () => {
    expect(maplibreProjection(MapProjection.GLOBE)).toBe('globe')
    expect(maplibreProjection(MapProjection.MERCATOR)).toBe('mercator')
    expect(maplibreProjection(undefined)).toBe('mercator')
  })

  test("Mapbox's own projections fall back rather than reaching MapLibre", () => {
    const mapboxOnly = Object.values(MapProjection).filter(
      p => !ENGINE_PROJECTIONS[MapEngine.MAPLIBRE].includes(p),
    )
    expect(mapboxOnly.length).toBeGreaterThan(0)
    expect(mapboxOnly.map(maplibreProjection)).toEqual(mapboxOnly.map(() => 'mercator'))
  })

  /**
   * MapLibre scatters the globe's halo from the style's light, which the
   * strategy keeps pointed at the real sun for building shadows — so a halo
   * lights one limb of the globe and darkens the other, under the day/night
   * layer's own terminator. Off in every style that has a sky.
   */
  test('no atmosphere doubles the day/night layer', () => {
    const styles = [
      buildMapStyle({ ...opts, theme: 'light' } as any),
      buildMapStyle({ ...opts, theme: 'dark' } as any),
      buildSatelliteStyle({ ...opts, hybrid: false, imagery: [] } as any),
      buildSatelliteStyle({ ...opts, hybrid: true, imagery: [] } as any),
    ]
    expect(styles.map(s => s.sky?.['atmosphere-blend'])).toEqual([0, 0, 0, 0])
  })

  /**
   * Two entries in the picker that draw the same thing would read as a setting
   * that does nothing, which is how the Mapbox-only projections behaved here
   * before they were filtered out of it.
   */
  test("every projection MapLibre is offered draws something different", () => {
    const offered = ENGINE_PROJECTIONS[MapEngine.MAPLIBRE]
    expect(new Set(offered.map(maplibreProjection)).size).toBe(offered.length)
  })
})

/**
 * The label system, retuned after Apple Maps: weight, ink, halo and leading
 * carry the hierarchy, not size alone. See `TYPOGRAPHY` in
 * `convert-basemap-style.mjs` for what each rung is and why.
 *
 * Asserted on the generated spec rather than on the table, so a layer that
 * slips out of the pass — renamed upstream, added by a later MapTiler release
 * — fails here instead of shipping in MapTiler's own near-black-on-a-traced-
 * outline treatment, a weight and a halo away from everything around it.
 */
describe('label typography', () => {
  /** Layers that actually letter something. */
  const lettered = layers.filter(l => l.type === 'symbol' && l.layout?.['text-field'])

  /**
   * Sign lettering rather than map lettering: these sit inside sprite art
   * whose size and weight are fixed where that art is generated.
   */
  const SHIELDS = ['Highway junction', 'Highway shield']

  test('there are labels to check', () => {
    expect(lettered.length).toBeGreaterThan(15)
  })

  /** Only these Geist faces are generated; see `build-glyphs.mjs`. */
  test('every label names a weight we ship', () => {
    const faces = new Set(lettered.map(l => JSON.stringify(l.layout['text-font'])))
    for (const f of faces) {
      expect(['Geist Regular', 'Geist Medium', 'Geist SemiBold', 'Geist Bold', 'Geist Italic']).toContain(
        JSON.parse(f)[0],
      )
    }
  })

  /**
   * The rungs, in order. A station name outranks a POI outranks a street,
   * and on a map whose sizes are already decided by zoom, weight is what
   * says so — lettering all three the same is how a dense block turns into
   * one undifferentiated field of names.
   */
  test('weight rises with what the label is', () => {
    const WEIGHT = { 'Geist Regular': 0, 'Geist Medium': 1, 'Geist SemiBold': 2, 'Geist Bold': 3 }
    const faceOf = (id: string) =>
      WEIGHT[layers.find(l => l.id === id)!.layout['text-font'][0] as keyof typeof WEIGHT]

    const street = faceOf('Road labels')
    const poi = faceOf('POI')
    const station = faceOf('Station')
    expect(street).toBeLessThan(poi)
    expect(poi).toBeLessThan(station)
  })

  /**
   * MapTiler's 1px halo traces the letters, which at map sizes reads as a
   * second glyph behind the first. Apple's holds a gap instead: wider, and
   * soft enough that it has no edge of its own.
   */
  test.each(lettered.filter(l => !SHIELDS.includes(l.id)).map(l => [l.id, l]))(
    '%s: the halo holds a gap rather than tracing the letters',
    (_id, l: any) => {
      const width = l.paint['text-halo-width']
      // A zoom ramp is its own answer; only flat widths are checked here.
      if (typeof width === 'number') expect(width).toBeGreaterThanOrEqual(1.2)
      expect(l.paint['text-halo-color']).toBeDefined()
    },
  )

  /** A four-word shop name has to read as one block, not four lines. */
  test.each(
    lettered.filter(l => l.layout['text-line-height'] !== undefined).map(l => [l.id, l]),
  )('%s: wrapped names are set tight', (_id, l: any) => {
    // MapLibre's own default is 1.2, which is body-copy leading.
    expect(l.layout['text-line-height']).toBeLessThan(1.2)
  })

  test('the POI labels all take the tight leading', () => {
    const poi = layers.filter(l => l['source-layer'] === 'poi' && l.type === 'symbol')
    for (const l of poi) expect(l.layout['text-line-height'], l.id).toBe(1.05)
  })

  /**
   * Past this zoom the POIs are what the map is being read for, so the
   * streets go to small tracked capitals and step back — Apple's move, and
   * what keeps a close-in map legible at a density that would be noise.
   */
  describe('streets step back where the POIs take over', () => {
    const road = () => layers.find(l => l.id === 'Road labels')!
    /** A zoom `step`'s value at a zoom: its default, then each stop it passes. */
    const at = (prop: any, zoom: number) => {
      const [, , fallback, ...stops] = prop as any[]
      let value = fallback
      for (let i = 0; i < stops.length; i += 2) if (zoom >= stops[i]) value = stops[i + 1]
      return value
    }

    test('capitals, tracking and a lighter ink arrive together', () => {
      const { layout, paint } = road()
      // Every one of them is a step on zoom, and they all step at the same one.
      const zoomOf = (prop: any) => (prop as any[])[3]
      const caps = zoomOf(layout['text-transform'])
      expect(zoomOf(layout['text-letter-spacing'])).toBe(caps)
      expect(zoomOf(paint['text-color'])).toBe(caps)

      expect(at(layout['text-transform'], caps - 1)).toBe('none')
      expect(at(layout['text-transform'], caps)).toBe('uppercase')
      // Tracking belongs to the capitals: interpolated onto mixed case it
      // would only read as loose.
      expect(at(layout['text-letter-spacing'], caps - 1)).toBe(0)
      expect(at(layout['text-letter-spacing'], caps)).toBeGreaterThan(0.05)
      expect(at(paint['text-color'], caps)).toBe('@label_ink_road_minor')
    })

    /** Capitals read larger than mixed case at the same point size. */
    test('the size drops where the capitals arrive', () => {
      const [, , , ...stops] = road().layout['text-size'] as any[]
      const caps = (road().layout['text-transform'] as any[])[3]
      // Stops are (zoom, size) pairs, so only even positions are zooms.
      const zooms = stops.filter((_: unknown, i: number) => i % 2 === 0)
      const sizeAt = (z: number) => stops[stops.indexOf(z, zooms.indexOf(z) * 2) + 1]
      const before = zooms[zooms.indexOf(caps) - 1]
      expect(sizeAt(caps)).toBeLessThan(sizeAt(before))
    })
  })

  /**
   * Two ink families, deliberately apart: a cool slate for names of things,
   * a warm grey for the streets they sit on. A street name in the same ink
   * as a place name competes with it for the same rung.
   */
  test('streets and places are lettered in different families', () => {
    const inkOf = (id: string) => JSON.stringify(layers.find(l => l.id === id)!.paint['text-color'])
    expect(inkOf('Road labels')).toContain('@label_ink_road')
    expect(inkOf('Town labels')).toContain('@label_ink_strong')
    expect(inkOf('Road labels')).not.toContain('@label_ink_strong')
  })

  /**
   * Contrast is what makes the retune a retune rather than a wash. Every ink
   * clears 4.5:1 against the surface it is lettered on — white for the
   * streets, the flavor's own ground for the rest.
   */
  test.each([
    ['light', lightTokens as Record<string, string>, 'hsl(0, 0%, 100%)'],
    ['dark', darkTokens as Record<string, string>, 'hsl(211, 22%, 34%)'],
  ])('%s: every label ink clears 4.5:1 on the surface it sits on', (_flavor, tokens, road) => {
    const inks = Object.keys(tokens).filter(k => k.startsWith('label_ink_'))
    expect(inks.length).toBeGreaterThan(3)
    const ground = tokens.background_background_color
    for (const ink of inks) {
      const on = ink.startsWith('label_ink_road') ? road : ground
      expect(contrastRatio(tokens[ink], on), `${ink} on ${on}`).toBeGreaterThanOrEqual(4.5)
    }
  })
})

type Rgb = [number, number, number]

/** An `hsl()` or `#rgb` colour as 0–1 channels. */
function toRgb(color: string): Rgb {
  const hsl = /hsla?\(\s*([\d.]+)[,\s]+([\d.]+)%[,\s]+([\d.]+)%/.exec(color)
  if (!hsl) {
    const hex = color.replace('#', '')
    return [0, 1, 2].map(i => parseInt(hex.slice(i * 2, i * 2 + 2), 16) / 255) as Rgb
  }
  const [h, s, l] = [+hsl[1] / 360, +hsl[2] / 100, +hsl[3] / 100]
  const a = s * Math.min(l, 1 - l)
  const f = (n: number) => {
    const k = (n + h * 12) % 12
    return l - a * Math.max(-1, Math.min(k - 3, 9 - k, 1))
  }
  return [f(0), f(8), f(4)]
}

/** Half of `a` over `b`, where a fill draws at half opacity. */
function mix(a: string, b: string): Rgb {
  const [x, y] = [toRgb(a), toRgb(b)]
  return [0, 1, 2].map(i => (x[i] + y[i]) / 2) as Rgb
}

/** WCAG relative luminance of an `hsl()` or `#rgb` colour. */
function relativeLuminance(color: string | Rgb): number {
  const rgb = typeof color === 'string' ? toRgb(color) : color
  const lin = rgb.map(c => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4))
  return 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2]
}

function contrastRatio(a: string, b: string): number {
  const [x, y] = [relativeLuminance(a), relativeLuminance(b)].sort((p, q) => q - p)
  return (x + 0.05) / (y + 0.05)
}

/**
 * The cycling network, painted onto the road instead of over it.
 *
 * The guarantee the whole approach rests on: a green road is exactly as wide
 * as the road it replaces, at every zoom, because it is drawn with that road's
 * own width expression rather than a second ramp cut to look similar. These
 * tests assert that on the generated spec, so a hand-edit that breaks the
 * link — or a regenerated spec that renames a road layer — fails here.
 */
describe('cycling surface', () => {
  const twins = layers.filter(l => l.id.endsWith(CYCLING_SUFFIX))
  const baseOf = (l: any) =>
    layers.find(b => b.id === l.id.slice(0, -CYCLING_SUFFIX.length))

  test('every road surface and casing has a twin', () => {
    const ids = twins.map(t => t.id)
    // Each rung twice: at grade, and again on the deck it is carried over.
    const TINTED = [
      'Minor road', 'Minor road outline',
      'Major road', 'Major road outline',
      'Highway', 'Highway outline',
      'Minor road bridge', 'Minor road outline bridge',
      'Major road bridge', 'Major road outline bridge',
      'Highway bridge', 'Highway outline bridge',
      'Path', 'Path outline',
      'Path bridge', 'Path outline bridge',
    ]
    expect(ids.slice().sort()).toEqual(TINTED.map(id => id + CYCLING_SUFFIX).sort())
  })

  test.each(twins.map(l => [l.id, l]))('%s: derives from a real road layer', (_id, l: any) => {
    expect(baseOf(l)).toBeDefined()
  })

  /** The point of the exercise. */
  test.each(twins.map(l => [l.id, l]))('%s: is exactly its road’s width', (_id, l: any) => {
    const base = baseOf(l)!
    expect(l.paint['line-width']).toEqual(base.paint['line-width'])
    // The path casing draws its stroke outside a gap the width of the surface;
    // a twin that dropped the gap would paint over the path it outlines.
    expect(l.paint['line-gap-width']).toEqual(base.paint['line-gap-width'])
  })

  test.each(twins.map(l => [l.id, l]))('%s: sits directly above its road', (_id, l: any) => {
    const at = layers.indexOf(l)
    expect(layers[at - 1].id).toBe(baseOf(l)!.id)
  })

  test.each(twins.map(l => [l.id, l]))('%s: ships hidden', (_id, l: any) => {
    expect(l.layout.visibility).toBe('none')
  })

  /**
   * The twin draws where its road draws and nowhere else, so the cycling
   * clause has to *narrow* the road's filter rather than replace it —
   * otherwise a tinted tunnel appears under a map that draws no tunnel.
   */
  test.each(twins.map(l => [l.id, l]))('%s: narrows its road’s filter', (_id, l: any) => {
    const base = baseOf(l)!
    expect(l.filter[0]).toBe('all')
    expect(JSON.stringify(l.filter)).toContain('"bicycle"')
    expect(JSON.stringify(l.filter)).toContain('"designated"')
    if (base.filter) expect(l.filter.length).toBeGreaterThan(1)
  })

  /**
   * Access is not provision. `bicycle=yes` is on most of the residential grid
   * and tinting it paints whole neighbourhoods green while saying nothing
   * about where it is good to ride.
   */
  test('permission alone does not tint a road', () => {
    for (const l of twins) expect(JSON.stringify(l.filter)).not.toContain('"yes"')
  })

  test('the toggle finds every one of them', () => {
    for (const l of twins) expect(layerGroups.cycling).toContain(l.id)
  })

  test('the tint is green in both flavors', () => {
    for (const tokens of [lightTokens, darkTokens] as Record<string, string>[]) {
      for (const name of ['cycling_surface', 'cycling_casing']) {
        const hue = Number(/hsl\(\s*([\d.]+)/.exec(tokens[name])![1])
        expect(hue, `${name} ${tokens[name]}`).toBeGreaterThan(100)
        expect(hue, `${name} ${tokens[name]}`).toBeLessThan(180)
      }
    }
  })

  /**
   * The filters, run against real OpenMapTiles features — the shapes the
   * Brooklyn tiles actually carry. A tint that selects nothing is invisible
   * and a tint that selects everything is a green map, and neither shows up
   * in a filter that merely compiles.
   */
  describe('what the tint selects', () => {
    const matches = (layerId: string, properties: Record<string, unknown>) => {
      const l = layers.find(x => x.id === layerId)!
      const f = featureFilter(l.filter, `${layerId}.filter`)
      return f.filter(
        { zoom: 16 } as any,
        { type: 2, properties } as any,
        {} as any,
      )
    }

    test.each([
      // A way BUILT for bikes keeps its own cased mark; see the cycling
      // layer templates. Only ways MARKED for bikes are painted as roads.
      ['a dedicated cycleway', 'Path (cycling)', { class: 'path', subclass: 'cycleway' }, false],
      ['a footpath bikes are designated on', 'Path (cycling)', { class: 'path', subclass: 'footway', bicycle: 'designated' }, true],
      ['a plain footpath', 'Path (cycling)', { class: 'path', subclass: 'footway' }, false],
      ['a street bikes are designated on', 'Minor road (cycling)', { class: 'minor', bicycle: 'designated' }, true],
      ['a street bikes are merely allowed on', 'Minor road (cycling)', { class: 'minor', bicycle: 'yes' }, false],
      ['a street with nothing said about bikes', 'Minor road (cycling)', { class: 'minor' }, false],
      ['a road told to use the sidepath', 'Minor road (cycling)', { class: 'minor', bicycle: 'use_sidepath' }, false],
    ])('%s', (_what, layerId, properties, expected) => {
      expect(matches(layerId as string, properties as any)).toBe(expected)
    })

    /**
     * The road's own filter still applies. A tunnel is not drawn by the layer
     * this twin derives from, so the twin must not draw one either — a green
     * ribbon through a hillside with no road under it.
     */
    test('a designated way in a tunnel stays untinted, as its road does', () => {
      expect(matches('Minor road (cycling)', { class: 'minor', bicycle: 'designated', brunnel: 'tunnel' })).toBe(false)
    })
  })

  /** A casing has to be darker than the surface it edges, or it is not an edge. */
  test('the casing is deeper than the surface', () => {
    for (const tokens of [lightTokens, darkTokens] as Record<string, string>[]) {
      const light = (n: string) => Number(/([\d.]+)%\)/.exec(tokens[n])![1])
      expect(light('cycling_casing')).toBeLessThan(light('cycling_surface'))
    }
  })
})

/**
 * Where an overlay actually lands in the style we ship.
 *
 * `layer-slots.test.ts` checks the rule against a hand-written stack; this
 * checks it against the real one, because that is where it went wrong — a
 * bike lane drew across a station name on a map where every unit test passed.
 */
describe('slot anchors in the shipped style', () => {
  const built = buildLayers({ flavor: 'light' }) as any[]
  const at = (id: string | undefined) => built.findIndex(l => l.id === id)

  const firstOfType = (type: string) => built.findIndex(l => l.type === type)

  test('middle lands above every road and below every label', () => {
    const anchor = at(slotBeforeId(built, 'middle'))
    expect(anchor).toBeGreaterThan(-1)
    // Nothing lettered draws below it.
    expect(anchor).toBeLessThanOrEqual(firstOfType('symbol'))
    // Every road does.
    for (const id of ['Minor road', 'Major road', 'Highway', 'Path']) {
      expect(at(id), id).toBeLessThan(anchor)
    }
  })

  /**
   * A deck is the top of the network and the basemap draws it over every road,
   * so a mark anchored below one is lost wherever a way crosses a bridge —
   * which reads as a gap in the network rather than as a bridge.
   */
  test('bridge lands above every deck and under the buildings', () => {
    const anchor = at(slotBeforeId(built, 'bridge'))
    expect(anchor).toBeGreaterThan(-1)
    for (const id of ['Path outline bridge', 'Path bridge', 'Minor road']) {
      expect(at(id), id).toBeLessThan(anchor)
    }
    // Ground, still: a line floating over the buildings is not on the ground.
    expect(anchor).toBeLessThanOrEqual(at('Building'))
  })

  /**
   * A tunnel is the one thing that belongs under the network. Drawn in the
   * basemap's own tunnel band, the road above it draws over the crossing and
   * the way reads as dipping under rather than as running across.
   */
  test('tunnel lands above the basemap’s tunnels and below its surface', () => {
    const anchor = at(slotBeforeId(built, 'tunnel'))
    expect(anchor).toBeGreaterThan(-1)
    for (const id of ['Tunnel', 'Footway tunnel']) {
      expect(at(id), id).toBeLessThan(anchor)
    }
    for (const id of ['Minor road', 'Path', 'Path bridge']) {
      expect(at(id), id).toBeGreaterThan(anchor)
    }
  })

  /**
   * A mark on a way at grade belongs under the decks crossing over it, which
   * `middle` cannot say: a deck is drawn after everything at grade, so the
   * cycling network anchored there ran its green line across every viaduct.
   */
  test('grade lands above the network at grade and under the decks', () => {
    const anchor = at(slotBeforeId(built, 'grade'))
    expect(anchor).toBeGreaterThan(-1)
    for (const id of ['Minor road', 'Highway', 'Path']) {
      expect(at(id), id).toBeLessThan(anchor)
    }
    for (const id of ['Bridge', 'Minor road bridge', 'Path bridge']) {
      expect(at(id), id).toBeGreaterThan(anchor)
    }
  })

  test('the slots stack in the order they name', () => {
    const index = (slot: string) => at(slotBeforeId(built, slot))
    expect(index('bottom')).toBeLessThan(index('tunnel'))
    expect(index('tunnel')).toBeLessThan(index('grade'))
    expect(index('grade')).toBeLessThan(index('bridge'))
    expect(index('middle')).toBeLessThan(index('bridge'))
  })

  test('bottom lands above the fills and below every road', () => {
    const anchor = at(slotBeforeId(built, 'bottom'))
    expect(anchor).toBeGreaterThan(-1)
    for (const id of ['Minor road outline', 'Minor road', 'Highway']) {
      expect(at(id), id).toBeGreaterThan(anchor)
    }
    // The ground it sits on is still underneath.
    expect(built.slice(0, anchor).some(l => l.type === 'background')).toBe(true)
    expect(built.slice(0, anchor).every(l => l.type !== 'symbol')).toBe(true)
  })

  /**
   * The trap the first attempt fell into. The transit overlay inserts its
   * ribbons below the basemap's labels, so an anchor computed once against a
   * bare basemap puts a bike lane *above* them the moment transit is on.
   */
  test('with the transit network present, middle drops below its ribbons', () => {
    const withTransit = [...built]
    withTransit.splice(at('Minor road') + 1, 0, {
      id: 'portolan-ribbon-14-steady',
      type: 'line',
    } as any)
    expect(slotBeforeId(withTransit, 'middle')).toBe('portolan-ribbon-14-steady')
  })
})

/**
 * The on-street network, drawn from Barrelman onto the basemap's roads.
 *
 * Our own tiles cannot see a bike lane — a street tagged `cycleway:right=lane`
 * says nothing about `bicycle` — so the geometry is Barrelman's. The width
 * must not be: it is read off the road layer the tint sits on, with only the
 * property lookups rewritten, or a green street stops being street-width.
 */
describe('cycling ways from Barrelman', () => {
  const built = buildLayers({ flavor: 'light' }) as any[]
  const tints = built.filter(l => l.id.endsWith(CYCLING_WAYS_SUFFIX))
  const roadOf = (l: any) =>
    built.find(b => b.id === l.id.slice(0, -CYCLING_WAYS_SUFFIX.length))

  test('there is a tint for each rung of the network', () => {
    expect(tints.map(l => l.id).sort()).toEqual(
      CYCLING_WAYS_LAYER_IDS.filter(id => id.endsWith(CYCLING_WAYS_SUFFIX)).sort(),
    )
  })

  test.each(tints.map(l => [l.id, l]))('%s: sits directly over its road', (_id, l: any) => {
    expect(built[built.indexOf(l) - 1].id).toBe(roadOf(l)!.id)
  })

  /**
   * The width is the road's expression with `["get","class"]` swapped for the
   * mapping off Barrelman's `highway`. Rewriting it back has to give the road's
   * own expression exactly — that is the whole guarantee.
   */
  test.each(tints.map(l => [l.id, l]))('%s: is its road’s width', (_id, l: any) => {
    const road = roadOf(l)!
    const backToClass = (e: any): any =>
      Array.isArray(e)
        ? e[0] === 'match' && JSON.stringify(e[1]) === JSON.stringify(['get', 'highway'])
          ? ['get', 'class']
          : e.map(backToClass)
        : e
    expect(backToClass(l.paint['line-width'])).toEqual(road.paint['line-width'])
  })

  test.each(tints.map(l => [l.id, l]))('%s: ships hidden and opaque', (_id, l: any) => {
    expect(l.layout.visibility).toBe('none')
    // A translucent tint compounds wherever two ways overlap.
    expect(l.paint['line-opacity']).toBeUndefined()
  })

  test('permission alone is not tinted', () => {
    for (const l of tints) expect(JSON.stringify(l.filter)).not.toContain('bicycle_yes')
  })

  test('a street a signed route follows is tinted', () => {
    const minor = tints.find(l => l.id === `Minor road${CYCLING_WAYS_SUFFIX}`)!
    const f = featureFilter(minor.filter, 'filter')
    const draws = f.filter(
      { zoom: 16 } as any,
      { type: 2, properties: { highway: 'residential', infra_type: 'bicycle_route' } } as any,
      {} as any,
    )
    expect(draws).toBe(true)
  })

  test('the toggle reaches the Barrelman tint as well as the basemap twins', () => {
    for (const id of CYCLING_WAYS_LAYER_IDS) expect(layerGroups.cycling).toContain(id)
  })

  test('the style declares the source they read', () => {
    const style = buildMapStyle({ ...opts, theme: 'light' } as any)
    expect(style.sources[tints[0].source]).toBeDefined()
  })
})

/**
 * The markings on a tinted street: dash grammar, and which side they sit on.
 *
 * The grammar is CyclOSM's — the dash gap depicts the separation that is
 * missing, so solid is kerbed off, a short dash is paint, and a dot is a
 * marking in a lane shared with cars. `line-dasharray` takes no feature
 * expression, so each pattern is its own layer, and each side of the street
 * is its own layer again.
 */
describe('cycling markings', () => {
  const built = buildLayers({ flavor: 'light' }) as any[]
  const strokes = built.filter(l => l.id.startsWith('Cycling '))

  test('one layer per pattern per side, in each band', () => {
    expect(strokes).toHaveLength(12)
    for (const kind of ['track', 'lane', 'shoulder']) {
      for (const side of ['left', 'right']) {
        for (const band of ['', ' bridge']) {
          expect(strokes.map(l => l.id)).toContain(`Cycling ${kind} ${side}${band}`)
        }
      }
    }
  })

  /**
   * A marking follows its street across the basemap's split. Left in one band
   * above both, a lane marking on a street passing under a viaduct was drawn
   * across the deck carrying the traffic over it.
   */
  test('a marking is drawn in the band of the street it marks', () => {
    const at = (id: string) => built.findIndex(l => l.id === id)
    expect(at('Cycling lane right')).toBeLessThan(at('Bridge'))
    expect(at('Cycling lane right')).toBeGreaterThan(at('Minor road'))
    expect(at('Cycling lane right bridge')).toBeGreaterThan(at('Minor road bridge'))
    const draws = (id: string, properties: Record<string, unknown>) =>
      featureFilter(built.find(l => l.id === id)!.filter, `${id}.filter`)
        .filter({ zoom: 17 } as any, { type: 2, properties } as any, {} as any)
    const lane = { highway: 'residential', cycleway_right: 'lane' }
    expect(draws('Cycling lane right', lane)).toBe(true)
    expect(draws('Cycling lane right', { ...lane, bridge: true })).toBe(false)
    expect(draws('Cycling lane right bridge', lane)).toBe(false)
    expect(draws('Cycling lane right bridge', { ...lane, bridge: true })).toBe(true)
  })

  /** Solid = kerbed, short dash = paint, dot = shared with traffic. */
  test('the gap grows as the separation goes away', () => {
    const gap = (id: string) => {
      const dash = strokes.find(l => l.id === id)!.paint['line-dasharray']
      return dash ? dash[1] / dash[0] : 0
    }
    expect(gap('Cycling track right')).toBe(0)
    expect(gap('Cycling lane right')).toBeGreaterThan(0)
    expect(gap('Cycling shoulder right')).toBeGreaterThan(gap('Cycling lane right'))
  })

  /**
   * An edge-lane street gets no tint, so the strokes are its only mark and
   * have to draw well before the offset is meaningful. Below z16 they sit on
   * the centreline and read as one route.
   */
  test('they draw from z12, but only take a side at z16', () => {
    for (const l of strokes) {
      expect(l.minzoom).toBe(12)
      const [, , , ...stops] = l.paint['line-offset'] as any[]
      expect(stops[0]).toBe(15.5)
      expect(stops[1]).toBe(0)
    }
  })

  /**
   * The two treatments are exclusive: a street is either one you ride in, or
   * one with a strip at its edge. Tinting a street that has side lanes would
   * say you belong in the traffic between them.
   */
  test('a street with an edge lane is not also tinted', () => {
    const tinted = JSON.stringify(
      built.find(l => l.id === `Minor road${CYCLING_WAYS_SUFFIX}`)!.filter,
    )
    for (const edge of ['cycle_lane', 'cycle_track', 'shoulder']) {
      expect(tinted, edge).not.toContain(edge)
    }
    // And the ones you ride in get no side stroke.
    const sides = JSON.stringify(strokes.map(l => l.filter))
    for (const middle of ['shared_lane', 'bicycle_road', 'cycle_street']) {
      expect(sides, middle).not.toContain(middle)
    }
  })

  /**
   * The roads these marks sit on are not drawn where a way is in a tunnel, so a
   * mark on one is a green ribbon through a hillside with no road under it. The
   * dedicated-cycleway layers draw their tunnels in the basemap's tunnel band.
   */
  test('nothing paints a way that is in a tunnel', () => {
    const marks = [
      ...strokes,
      ...built.filter(l => l.id.endsWith(CYCLING_WAYS_SUFFIX)),
    ]
    for (const l of marks) {
      const f = featureFilter(l.filter, `${l.id}.filter`)
      const draws = (properties: Record<string, unknown>) =>
        f.filter({ zoom: 17 } as any, { type: 2, properties } as any, {} as any)
      expect(
        draws({ highway: 'residential', infra_type: 'cycle_lane', cycleway_right: 'lane', tunnel: true }),
        l.id,
      ).toBe(false)
      expect(
        draws({ highway: 'residential', infra_type: 'bicycle_road', tunnel: true }),
        l.id,
      ).toBe(false)
    }
    // And a surface way still is.
    const tint = built.find(l => l.id === `Minor road${CYCLING_WAYS_SUFFIX}`)!
    const f = featureFilter(tint.filter, 'tint.filter')
    expect(
      f.filter({ zoom: 17 } as any, { type: 2, properties: { highway: 'residential', infra_type: 'bicycle_road' } } as any, {} as any),
    ).toBe(true)
  })

  test('left and right are mirrored, and right is positive', () => {
    for (const kind of ['track', 'lane', 'shoulder']) {
      const right = strokes.find(l => l.id === `Cycling ${kind} right`)!
      const left = strokes.find(l => l.id === `Cycling ${kind} left`)!
      // Negating outputs only — the zoom stops are not the thing being mirrored.
      expect(scaleOutputs(right.paint['line-offset'], -1)).toEqual(
        left.paint['line-offset'],
      )
    }
  })

  /**
   * The offset has to be half the road, at every zoom and for every class, or
   * a marking drifts off the kerb it is describing. Evaluated against the real
   * road expression rather than compared structurally.
   */
  test.each([
    ['Minor road', 'minor', 'residential'],
    ['Minor road', 'service', 'service'],
    ['Minor road', 'secondary', 'secondary'],
    ['Minor road', 'tertiary', 'tertiary'],
    ['Major road', 'primary', 'primary'],
    ['Major road', 'trunk', 'trunk'],
    ['Highway', 'motorway', 'motorway'],
  ])(
    'the offset is half a %s on a %s',
    (roadLayer, cls, highway) => {
      const road = built.find(l => l.id === roadLayer)!
      const compile = (e: any) => {
        const r = (expression.createExpression as any)(
          e,
          latest.paint_line['line-width'],
          'layers[0].paint.line-width',
        )
        if (r.result !== 'success') throw new Error(r.value.join(', '))
        return r.value
      }
      const width = compile(road.paint['line-width'])
      const offset = compile(
        strokes.find(l => l.id === 'Cycling track right')!.paint['line-offset'],
      )
      const at = (properties: Record<string, unknown>) =>
        ({ type: 2, properties }) as any
      for (const zoom of [16, 17, 18, 19, 20, 22]) {
        const w = (width as any).evaluate({ zoom }, at({ class: cls }))
        const o = (offset as any).evaluate({ zoom }, at({ highway }))
        expect(o, `${cls} @z${zoom}`).toBeCloseTo(w / 2, 6)
      }
    },
  )

  test('below z16 both sides sit on the centreline', () => {
    const road = built.find(l => l.id === 'Minor road')!
    void road
    const r = (expression.createExpression as any)(
      strokes.find(l => l.id === 'Cycling track right')!.paint['line-offset'],
      latest.paint_line['line-width'],
      'layers[0].paint.line-width',
    )
    for (const zoom of [12, 14, 15, 15.4]) {
      const o = r.value.evaluate({ zoom }, { type: 2, properties: { highway: 'residential' } } as any)
      expect(o, `z${zoom}`).toBe(0)
    }
  })

  test('the toggle reaches them', () => {
    for (const l of strokes) expect(layerGroups.cycling).toContain(l.id)
  })

  /** Parks and street trees live at hue 95-100; a lane must not read as planting. */
  test('the green is cooler than the vegetation', () => {
    for (const l of strokes) {
      const hue = Number(/hsl\(\s*([\d.]+)/.exec(l.paint['line-color'])![1])
      expect(hue, l.id).toBeGreaterThan(140)
    }
  })
})

/**
 * Legibility of the markings, which is what the layer exists for.
 *
 * The first cut ramped width from z16 while the layers drew from z12, and
 * MapLibre clamps below a ramp's first stop — so across four zoom levels the
 * network drew at its thinnest exactly as the streets around it grew, and by
 * z17 it was the faintest thing on the map.
 */
describe('cycling markings are legible', () => {
  const built = buildLayers({ flavor: 'light' }) as any[]
  const strokes = built.filter(l => l.id.startsWith('Cycling '))
  const compile = (e: any) => {
    const r = (expression.createExpression as any)(
      e,
      latest.paint_line['line-width'],
      'layers[0].paint.line-width',
    )
    if (r.result !== 'success') throw new Error(r.value.join(', '))
    return r.value
  }

  test('the width ramp covers every zoom the layer draws at', () => {
    for (const l of strokes) {
      const [, , , ...stops] = l.paint['line-width'] as any[]
      expect(stops[0], l.id).toBeLessThanOrEqual(l.minzoom)
    }
  })

  test('a marking keeps growing with the street, and never thins', () => {
    const w = compile(strokes[0].paint['line-width'])
    let previous = 0
    for (const zoom of [12, 13, 14, 15, 16, 17, 18, 19, 20]) {
      const at = w.evaluate({ zoom }, { type: 2, properties: {} } as any)
      expect(at, `z${zoom}`).toBeGreaterThanOrEqual(previous)
      previous = at
    }
  })

  /**
   * Wide enough to read against the street it is painted on. A quarter of the
   * carriageway is about what a 1.5m lane is of a 10m road.
   */
  test('a marking is a real fraction of its street', () => {
    const road = compile(built.find(l => l.id === 'Minor road')!.paint['line-width'])
    const stroke = compile(strokes[0].paint['line-width'])
    for (const zoom of [16, 17, 18, 19]) {
      const w = road.evaluate({ zoom }, { type: 2, properties: { class: 'minor' } } as any)
      const s = stroke.evaluate({ zoom }, { type: 2, properties: {} } as any)
      expect(s / w, `z${zoom}`).toBeGreaterThan(0.15)
      // And not so wide it reads as the street having been repainted, which is
      // what the tint means and this deliberately does not.
      expect(s / w, `z${zoom}`).toBeLessThan(0.5)
    }
  })
})

/**
 * An offset is only meaningful when the geometry is the carriageway.
 *
 * Where OSM maps the provision as its own way beside the road — a
 * `highway=cycleway` sidepath — that line already sits where the lane is, and
 * offsetting it by half a road again puts it out on the pavement. Seen on
 * Bedford Avenue at z18: a dashed lane drawn clear of the street.
 */
describe('markings only offset from a carriageway', () => {
  const strokes = (buildLayers({ flavor: 'light' }) as any[]).filter(l =>
    l.id.startsWith('Cycling '),
  )

  test.each(strokes.map(l => [l.id, l]))('%s: requires a road highway', (_id, l: any) => {
    const clause = (l.filter as any[]).find(
      (c: any) =>
        Array.isArray(c) &&
        c[0] === 'match' &&
        JSON.stringify(c[1]) === JSON.stringify(['get', 'highway']),
    )
    expect(clause, `${l.id} does not gate on highway`).toBeDefined()
    const allowed: string[] = clause[2]
    expect(allowed).toContain('residential')
    expect(allowed).toContain('secondary')
    // A way built for bikes is drawn on its own geometry, never offset.
    expect(allowed).not.toContain('cycleway')
    expect(allowed).not.toContain('footway')
    expect(allowed).not.toContain('path')
  })
})

describe('road markings', () => {
  const style = buildMapStyle({ ...opts, theme: 'light', hdRoads: true })
  const laneSourceLayers = [ROAD_SURFACE_TILES, ROAD_MARKING_TILES]
  const ids = style.layers.map(l => l.id)
  const at = (id: string) => ids.indexOf(id)

  test('paint at grade goes over the ground roads and under every bridge', () => {
    expect(at('Road line')).toBeGreaterThan(at('Highway'))
    expect(at('Road line')).toBeLessThan(at('Minor road bridge'))
    expect(at('Road line bridge')).toBeGreaterThan(at('Highway bridge'))
  })

  test('the basemap roads fade to the carriageway asphalt rather than vanish', () => {
    const minor = style.layers.find(l => l.id === 'Minor road') as any
    expect(minor.paint['line-color'][0]).toBe('interpolate')
    const surface = style.layers.find(l => l.id === 'Road surface') as any
    expect(minor.paint['line-color'].at(-1)).toBe(surface.paint['fill-color'])
  })

  test('draws a turning loop\'s island over the basemap road running into it, not as asphalt', () => {
    const matches = (id: string, kind?: string) => {
      const layer = style.layers.find(l => l.id === id) as any
      return featureFilter(layer.filter, `${id}.filter`).filter({ zoom: 18 } as any, { type: 3, properties: kind ? { kind } : {} } as any)
    }
    expect(matches('Road surface')).toBe(true)
    expect(matches('Road surface', 'island')).toBe(false)
    expect(matches('Road island', 'island')).toBe(true)
    expect(matches('Road island')).toBe(false)
    expect(at('Road island')).toBeGreaterThan(at('Minor road'))
    expect(at('Road island')).toBeLessThan(at('Road line'))
  })

  test('paints a cycle track over a path in a bike lane\'s green, so a bridge deck\'s runs on off it unchanged', () => {
    const track = style.layers.find(l => l.id === 'Path cycle track') as any
    const matches = (properties: Record<string, string>) =>
      featureFilter(track.filter, 'Path cycle track.filter').filter({ zoom: 18 } as any, { type: 2, properties: { class: 'path', ...properties } } as any)
    expect(matches({ subclass: 'cycleway' })).toBe(true)
    expect(matches({ subclass: 'path', bicycle: 'designated' })).toBe(true)
    expect(matches({ subclass: 'path', bicycle: 'designated', foot: 'designated' })).toBe(false)
    expect(matches({ subclass: 'path', bicycle: 'designated', foot: 'designated', segregated: 'yes' })).toBe(true)
    expect(matches({ subclass: 'footway' })).toBe(false)
    expect(matches({ subclass: 'footway', bicycle: 'designated' })).toBe(false)
    expect(at('Path cycle track casing')).toBe(at('Path (cycling)') + 1)
    expect(at('Path cycle track')).toBe(at('Path (cycling)') + 2)
    const line = style.layers.find(l => l.id === 'Path cycle track shared') as any
    const dashed = (properties: Record<string, string>) =>
      featureFilter(line.filter, 'shared.filter').filter({ zoom: 18 } as any, { type: 2, properties: { class: 'path', ...properties } } as any)
    expect(dashed({ subclass: 'path', bicycle: 'designated', foot: 'designated' })).toBe(true)
    expect(line.paint['line-dasharray']).toBeDefined()
    const casing = style.layers.find(l => l.id === 'Path cycle track casing') as any
    expect(featureFilter(casing.filter, 'casing.filter').filter({ zoom: 18 } as any, { type: 2, properties: { class: 'path', subclass: 'path', bicycle: 'designated', foot: 'designated' } } as any)).toBe(false)
    expect(dashed({ subclass: 'cycleway' })).toBe(false)
    expect(dashed({ subclass: 'path', bicycle: 'designated', foot: 'designated', segregated: 'yes' })).toBe(false)
    expect(at('Path bridge cycle track')).toBe(at('Path bridge (cycling)') + 2)
    expect(at('Path cycle track shared')).toBe(at('Path cycle track') + 1)
    const lanes = style.layers.find(l => l.id === 'Road lane fill') as any
    expect(lanes.paint['fill-color'].at(-1)).toBe(track.paint['line-color'])
  })

  test('draws hatching bars on their own layer, wider than lane lines', () => {
    const matches = (id: string, properties: Record<string, string>) => {
      const layer = style.layers.find(l => l.id === id) as any
      return featureFilter(layer.filter, `${id}.filter`).filter({ zoom: 18 } as any, { type: 2, properties } as any)
    }
    const hatch = { kind: 'hatch', pattern: 'solid', color: 'yellow' }
    expect(matches('Road hatch', hatch)).toBe(true)
    expect(matches('Road line', hatch)).toBe(false)
    expect(matches('Road line', { kind: 'restriction', pattern: 'solid', color: 'yellow' })).toBe(true)
    const width = (id: string) => (style.layers.find(l => l.id === id) as any).paint['line-width'].at(-1)
    expect(width('Road hatch')).toBeGreaterThan(width('Road line'))
  })

  test('every lane fill is edged, just above it, by a hairline of its own colour', () => {
    const fills = style.layers.filter((l: any) => l.type === 'fill' && laneSourceLayers.includes(l['source-layer'])) as any[]
    expect(fills.length).toBeGreaterThan(0)
    for (const f of fills) {
      const edge = style.layers[at(f.id) + 1] as any
      expect(edge.type, f.id).toBe('line')
      expect(edge.filter).toEqual(f.filter)
      expect(edge.paint['line-color']).toEqual(f.paint['fill-color'])
    }
  })

  test('underground road tunnels give way to the street above them', () => {
    const tunnel = style.layers.find(l => l.id === 'Tunnel') as any
    const parsed = expression.createPropertyExpression(
      tunnel.paint['line-opacity'], 'Tunnel.paint.line-opacity', (latest as any).paint_line['line-opacity'])
    expect(parsed.result).toBe('success')
    const evaluate = (layer: number) => (parsed as any).value.evaluate({ zoom: 18 }, { properties: { layer } })
    expect(evaluate(-1)).toBe(0)
    expect(evaluate(0)).toBeGreaterThan(0)
    expect(buildMapStyle({ ...opts, theme: 'light' }).layers.find(l => l.id === 'Tunnel')).toMatchObject({ paint: { 'line-opacity': 0.6 } })
  })
})

describe('HD roads and railways', () => {
  const ids = buildMapStyle({ ...opts, theme: 'light', hdRoads: true }).layers.map(l => l.id)

  test('draws track at grade over the lane-level road, where the two cross', () => {
    expect(ids.indexOf('Major rail')).toBeGreaterThan(ids.indexOf('Road surface'))
    expect(ids.indexOf('Minor rail')).toBeGreaterThan(ids.indexOf('Stop line'))
  })

  test('leaves the tunnel slot where it was, under the roads at grade', () => {
    const at = (hdRoads: boolean) => {
      const layers = buildMapStyle({ ...opts, theme: 'light', hdRoads }).layers as any[]
      return layers[aboveTunnelsIndex(layers)!].id
    }
    expect(at(true)).toBe(at(false))
  })

  test('shows the signal symbol under the labels without HD roads', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light' }).layers as any[]
    const signal = layers.findIndex(l => l.id === 'Traffic signal')
    expect(signal).toBeLessThan(layers.findIndex(l => l.type === 'symbol' && l.id !== 'Traffic signal'))
  })

  test('keeps light rail and trams in tunnels under the road', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light', hdRoads: true }).layers as any[]
    const tunnel = layers.find(l => l.id === 'Minor rail tunnel')
    expect(layers.indexOf(tunnel)).toBeLessThan(ids.indexOf('Road surface'))
    const tram = { properties: { class: 'transit', subclass: 'tram', brunnel: 'tunnel' }, type: 2 } as any
    const lifted = layers.find(l => l.id === 'Minor rail')
    expect(featureFilter(lifted.filter, 'lifted.filter').filter({ zoom: 17 } as any, tram)).toBe(false)
    expect(featureFilter(tunnel.filter, 'tunnel.filter').filter({ zoom: 17 } as any, tram)).toBe(true)
  })

  test('keeps a bridge deck over the track it crosses', () => {
    expect(ids.indexOf('Major road bridge')).toBeGreaterThan(ids.indexOf('Major rail'))
  })

  test('paints only road glyphs on the road, and gives a signal its own symbol', () => {
    const style = buildMapStyle({ ...opts, theme: 'light', hdRoads: true })
    const glyphs = style.layers.find(l => l.id === 'Road glyph') as any
    expect(JSON.stringify(glyphs.filter)).toContain('road-')
    expect(style.layers.find(l => l.id === 'Traffic signal')).toMatchObject({ layout: { 'icon-image': 'traffic-signals' } })
  })

  test('hands the one-way arrows over from the centreline to the lanes as drawn', () => {
    const layers = buildMapStyle({ ...opts, theme: 'light', hdRoads: true }).layers as any[]
    const centreline = layers.find(l => l.id === 'Oneway')
    const lanes = layers.find(l => l.id === 'Oneway lanes')
    const opacity = (layer: any, zoom: number) =>
      (expression.createExpression(layer.paint['icon-opacity'], latest.paint_symbol['icon-opacity'] as any) as any).value.evaluate({ zoom })
    expect(lanes).toMatchObject({ 'source-layer': ROAD_GLYPH_TILES, filter: ['==', ['get', 'glyph'], 'oneway'] })
    expect(opacity(centreline, 17)).toBe(0)
    expect(opacity(lanes, 15)).toBe(0)
    expect(opacity(lanes, 17)).toBeGreaterThan(0)
    expect(layers.indexOf(lanes)).toBe(layers.indexOf(centreline) + 1)
  })
})

describe('HD roads off', () => {
  const style = buildMapStyle({ ...opts, theme: 'light' })
  const laneTiles = [ROAD_SURFACE_TILES, ROAD_MARKING_TILES, ROAD_GLYPH_TILES]

  test('draws no lane geometry, at grade or on a deck', () => {
    expect(style.layers.filter(l => laneTiles.includes((l as any)['source-layer']) && l.type !== 'symbol' && !l.id.startsWith('Keep '))).toEqual([])
  })

  test('still keeps the glyphs that signals and crossing gear stand on, and their symbol', () => {
    expect(style.layers.some(l => l.id === `Keep ${ROAD_GLYPH_TILES}`)).toBe(true)
    expect(style.layers.some(l => l.id === 'Traffic signal')).toBe(true)
  })

  test('leaves the basemap roads their own colour and casing', () => {
    const minor = style.layers.find(l => l.id === 'Minor road') as any
    const casing = style.layers.find(l => l.id === 'Minor road outline') as any
    expect(minor.paint['line-color'][0]).not.toBe('interpolate')
    expect(JSON.stringify(casing.paint['line-opacity'] ?? 1)).not.toContain('interpolate')
  })
})

describe('read-only detail layers', () => {
  test('each has a style layer, so overzoomed tiles keep it', () => {
    const used = new Set(buildMapStyle({ ...opts, theme: 'light' }).layers.map((l: any) => l['source-layer']))
    for (const sourceLayer of READ_ONLY_DETAIL_TILES) expect(used.has(sourceLayer), sourceLayer).toBe(true)
  })
})

describe('golf courses', () => {
  for (const flavor of ['light', 'dark'] as const) {
    const ids = (buildLayers({ flavor }) as any[]).map(l => l.id)
    const at = (id: string) => ids.indexOf(id)

    test(`${flavor}: bunkers paint over basemap sand, holes over water`, () => {
      expect(at(GOLF_SURFACE_LAYER)).toBeGreaterThan(at('Sand'))
      expect(at(GOLF_SURFACE_LAYER)).toBeLessThan(at('Water'))
      expect(at(GOLF_HOLE_LAYER)).toBeGreaterThan(at('Water'))
    })

    test(`${flavor}: hole numbers are written like park names`, () => {
      const layers = buildLayers({ flavor }) as any[]
      const park = layers.find(l => l.id === 'POI')
      const hole = layers.find(l => l.id === GOLF_HOLE_LABEL_LAYER)
      expect(hole.layout['text-font']).toEqual(park.layout['text-font'])
      expect(hole.paint['text-halo-color']).toBe(park.paint['text-halo-color'])
      expect(JSON.stringify(park.paint['text-color'])).toContain(hole.paint['text-color'])
    })

    test(`${flavor}: hole numbers and pins sit under the basemap labels`, () => {
      expect(at(GOLF_PIN_LAYER)).toBeLessThan(at('River labels'))
      expect(at(GOLF_HOLE_LABEL_LAYER)).toBeLessThan(at('River labels'))
    })
  }

  test('hole numbers and pins are labels, not clickable places', () => {
    expect(layerGroups.detailLabels).toEqual(expect.arrayContaining([GOLF_HOLE_LABEL_LAYER, GOLF_PIN_LAYER, DISC_GOLF_BASKET_LAYER]))
    for (const id of layerGroups.detailLabels) expect(layerGroups.poi).not.toContain(id)
  })

  test('the pin icon is in the sprite', () => {
    const sprite = JSON.parse(readFileSync(resolvePath(WEB, 'public/sprites/parchment.json'), 'utf8'))
    expect(sprite['golf-pin']?.sdf).toBe(true)
  })
})

describe('ski areas', () => {
  const evaluate = (value: unknown, spec: any, properties: Record<string, unknown>) => {
    const parsed = expression.createPropertyExpression(value as any, 'value', spec)
    expect(parsed.result).toBe('success')
    return (parsed as any).value.evaluate({ zoom: 15 }, { properties })
  }
  const color = (flavor: 'light' | 'dark', properties: Record<string, unknown>) => {
    const c = evaluate(pisteColor(flavor), (latest as any).paint_line['line-color'], properties)
    return [c.r, c.g, c.b].map((v: number) => Math.round(v * 255)).join()
  }
  const run = (difficulty: string, scheme: string) => color('light', { piste: 'downhill', difficulty, scheme })

  test('a run takes the colour its region signs it with', () => {
    expect(run('easy', 'na')).toBe(run('novice', 'eu'))
    expect(run('easy', 'eu')).toBe(run('intermediate', 'na'))
    expect(run('intermediate', 'eu')).toBe(run('intermediate', 'jp'))
    expect(run('easy', 'jp')).toBe(run('easy', 'na'))
    expect(run('expert', 'na')).toBe(run('advanced', 'eu'))
    expect(new Set([run('easy', 'na'), run('easy', 'eu'), run('intermediate', 'eu'), run('advanced', 'na')]).size).toBe(4)
  })

  test('terrain parks are orange whatever their difficulty', () => {
    expect(color('light', { piste: 'snow_park', difficulty: 'easy', scheme: 'na' }))
      .toBe(run('freeride', 'na'))
  })

  test('North America signs a run by shape, everywhere else by a disc', () => {
    const icon = (difficulty: string, scheme: string, piste = 'downhill') =>
      evaluate(PISTE_ICON, (latest as any).layout_symbol['icon-image'], { piste, difficulty, scheme }).name
    expect(['easy', 'intermediate', 'advanced', 'expert'].map(d => icon(d, 'na')))
      .toEqual(['piste-circle', 'piste-square', 'piste-diamond', 'piste-double-diamond'])
    expect(['easy', 'intermediate', 'advanced', 'expert'].map(d => icon(d, 'eu'))).toEqual(Array(4).fill('piste-circle'))
    expect(icon('intermediate', 'eu', 'snow_park')).toBe('piste-park')
  })

  for (const flavor of ['light', 'dark'] as const) {
    const layers = buildLayers({ flavor }) as any[]
    const ids = layers.map(l => l.id)
    const at = (id: string) => ids.indexOf(id)

    test(`${flavor}: the resort lies under its glaciers and woods, the runs over them and under the rivers`, () => {
      expect(at(SKI_AREA_LAYER)).toBeLessThan(at('Glacier'))
      expect(at(PISTE_LAYER)).toBeGreaterThan(at('Wood'))
      expect(at(PISTE_LAYER)).toBeLessThan(at('River'))
    })

    test(`${flavor}: lifts replace the basemap's aerialways and leave the road labels`, () => {
      for (const id of BASEMAP_AERIALWAY_LAYERS) expect(ids).not.toContain(id)
      expect(at(LIFT_LAYER)).toBeGreaterThan(at('Building'))
      const roadLabels = featureFilter(layers[at('Road labels')].filter, 'Road labels.filter')
      const named = (properties: Record<string, unknown>) => roadLabels.filter({ zoom: 15 } as any, { type: 2, properties } as any)
      expect(named({ class: 'aerialway', subclass: 'chair_lift', name: 'Summit Quad' })).toBe(false)
      expect(named({ class: 'minor', name: 'Main Street' })).toBe(true)
    })

    test(`${flavor}: lift names follow the label language`, () => {
      const lang = buildLayers({ flavor, lang: 'de' }) as any[]
      const field = (id: string) => JSON.stringify(lang.find(l => l.id === id).layout['text-field'])
      expect(field(LIFT_LABEL_LAYER)).toBe(field('Road labels'))
    })

    test(`${flavor}: a run's sign and name are labels, hidden with the POIs`, () => {
      expect(at(PISTE_LABEL_LAYER)).toBeLessThan(at('River labels'))
      for (const id of [PISTE_SYMBOL_LAYER, PISTE_LABEL_LAYER]) {
        expect(layerGroups.detailLabels).toContain(id)
        expect(layerGroups.poi).not.toContain(id)
      }
      expect(layerGroups.roadLabels).toContain(LIFT_LABEL_LAYER)
    })
  }

  test('the run signs are in the sprite', () => {
    const sprite = JSON.parse(readFileSync(resolvePath(WEB, 'public/sprites/parchment.json'), 'utf8'))
    for (const icon of ['piste-circle', 'piste-square', 'piste-diamond', 'piste-double-diamond', 'piste-park']) {
      expect(sprite[icon]?.sdf, icon).toBe(true)
    }
  })
})

describe('running tracks and circuits', () => {
  for (const flavor of ['light', 'dark'] as const) {
    const layers = buildLayers({ flavor }) as any[]
    const ids = layers.map(l => l.id)
    const at = (id: string) => ids.indexOf(id)
    const drawn = (id: string, properties: Record<string, unknown>, type = 2) =>
      featureFilter(layers[at(id)].filter, `${id}.filter`).filter({ zoom: 18 } as any, { type, properties } as any)

    test(`${flavor}: tracks lie under the pitches inside them`, () => {
      expect(at(TRACK_SURFACE_LAYER)).toBeLessThan(at('Pitch surface'))
      expect(at(TRACK_LANE_LAYER)).toBeLessThan(at('Pitch surface'))
    })

    test(`${flavor}: an oval gets a line between each pair of lanes`, () => {
      const laneLines = (properties: Record<string, unknown>) =>
        ids.filter(id => id.startsWith(TRACK_LANE_LAYER) && drawn(id, properties)).length
      expect(laneLines({ kind: 'oval' })).toBe(5)
      expect(laneLines({ kind: 'oval', lanes: 8 })).toBe(7)
      expect(laneLines({ kind: 'oval', lanes: 4 })).toBe(3)
      expect(laneLines({ kind: 'surface', lanes: 8 })).toBe(0)
    })

    test(`${flavor}: circuits are drawn over the side streets, at grade only`, () => {
      expect(at(RACEWAY_LAYER)).toBeGreaterThan(at('Minor road'))
      expect(at(RACEWAY_LAYER)).toBeLessThan(at('Major road'))
      expect(drawn(RACEWAY_LAYER, { class: 'raceway' })).toBe(true)
      expect(drawn(RACEWAY_LAYER, { class: 'raceway', brunnel: 'bridge' })).toBe(false)
      expect(drawn(RACEWAY_LAYER, { class: 'minor' })).toBe(false)
    })
  }
})

describe('disc golf', () => {
  test('the basket is in the sprite, and a label rather than a place', () => {
    const sprite = JSON.parse(readFileSync(resolvePath(WEB, 'public/sprites/parchment.json'), 'utf8'))
    expect(sprite['disc-golf-basket']?.sdf).toBe(true)
    expect(layerGroups.detailLabels).toContain(DISC_GOLF_BASKET_LAYER)
    expect(layerGroups.poi).not.toContain(DISC_GOLF_BASKET_LAYER)
  })
})

describe('indoor layers', () => {
  test('names only glyphs the sprite carries', async () => {
    const { POI_ART } = await import('./indoor-layers')
    const sprite = (await import('../../../public/sprites/parchment.json')).default as Record<string, unknown>
    expect(POI_ART.filter(name => !(`badge-${name}` in sprite))).toEqual([])
  })

  test('takes the buildings a floor plan stands in out of every 3D building layer', () => {
    setBarrelmanBuildingsReady(true)
    const layers = (buildLayers({ flavor: 'light' }) as any[]).filter(l => l['source-layer'] === BUILDING_3D_TILES)
    setBarrelmanBuildingsReady(null)
    expect(layers.length).toBeGreaterThan(0)
    for (const l of layers) expect(JSON.stringify(hidingReplaced(l).paint), l.id).toContain('"feature-state","inside"')
  })
  test('leaves the gates and places a floor plan draws to it', () => {
    const layers = (buildLayers({ flavor: 'light' }) as any[])
    const gate = layers.find(l => l.id === 'Airport gate')
    expect(JSON.stringify(gate?.filter)).toContain('indoorPlaces')
    const pois = layers.filter(l => l.type === 'symbol' && l['source-layer'] === 'poi')
    expect(pois.length).toBeGreaterThan(0)
    for (const l of pois) expect(JSON.stringify(l.filter), l.id).toContain('indoorPlaces')
  })
})

describe('fixtures', () => {
  const layers = buildLayers({ flavor: 'light' }) as any[]
  const dots = layers.find(l => l.id === FIXTURE_DOTS_LAYER)
  const signs = layers.find(l => l.id === FIXTURE_LAYER)
  const shows = (layer: any, zoom: number, kind: string) =>
    featureFilter(layer.filter, layer.id, { indoorFixtures: '' }).filter({ zoom } as any, { type: 1, properties: { id: 'node/1', kind } } as any, {} as any)

  test('sign entrances and lifts under the places, in resolved colours', () => {
    for (const layer of [dots, signs]) {
      const at = layers.indexOf(layer)
      expect(at).toBeGreaterThan(-1)
      expect(JSON.stringify(layer)).not.toMatch(/@[a-z_]+/)
      expect(at).toBeLessThan(layers.findIndex(l => l.type === 'symbol' && l['source-layer'] === 'poi'))
    }
  })

  test.each(Object.keys(FIXTURE_ZOOMS.dot))('a %s is a dot, then a sign once close in, never both', kind => {
    const dotAt = (FIXTURE_ZOOMS.dot as any)[kind]
    const signAt = (FIXTURE_ZOOMS.sign as any)[kind]
    expect(shows(dots, dotAt - 1, kind)).toBe(false)
    expect(shows(dots, dotAt, kind)).toBe(true)
    expect(shows(signs, dotAt, kind)).toBe(false)
    expect(shows(dots, signAt, kind)).toBe(false)
    expect(shows(signs, signAt, kind)).toBe(true)
  })

  test('a dot wears the sign\'s own blue, see-through', () => {
    const tokenLayer = (fixtureLayers() as any[]).find(l => l.id === FIXTURE_DOTS_LAYER)
    expect(tokenLayer.paint['icon-color']).toBe('@poi_transit_ring')
    expect(tokenLayer.paint['icon-halo-color']).toBe('@poi_transit_plate')
    expect(JSON.stringify((fixtureLayers() as any[]).find(l => l.id === FIXTURE_LAYER).layout['icon-image'])).toContain('@poi_transit_ring')
    expect(dots.paint['icon-opacity']).toBeLessThan(1)
  })

  test('a dot never takes a label\'s place', () => {
    expect(dots.layout['icon-ignore-placement']).toBe(true)
  })
})

describe('indoor colours', () => {
  test('resolves every colour token in the indoor layers', () => {
    const indoor = (buildLayers({ flavor: 'light' }) as any[]).filter(l => l.id.startsWith('Indoor '))
    expect(JSON.stringify(indoor)).not.toMatch(/@[a-z_]+/)
  })
})

describe('indoor ground', () => {
  test('stands every indoor extrusion on the ground at its centre, where the venue is levelled', () => {
    const extrusions = (buildLayers({ flavor: 'light' }) as any[]).filter(l => l.id.startsWith('Indoor ') && l.type === 'fill-extrusion')
    expect(extrusions.length).toBeGreaterThan(0)
    for (const layer of extrusions) expect(layer.layout?.['fill-extrusion-ground'], layer.id).toBe('center')
  })
})

describe('poiBadgeColors', () => {
  const categoryColors = { education: 'hsl(30, 50%, 70%)' }

  test('are the colours the basemap badges a POI of that category with', () => {
    const education = (buildLayers({ flavor: 'dark', categoryColors }) as any[]).find(l => l.id === 'POI')
    const { plate, ink, ring, lift } = poiBadgeColors('education', 'dark', categoryColors)
    const image = JSON.stringify(education.layout['icon-image'])
    for (const color of [plate, ink, ring, lift]) expect(image).toContain(JSON.stringify(color))
    expect(JSON.stringify(education.paint['text-color'])).toContain(JSON.stringify(ink))
  })

  test('match tinting the category colour directly', () => {
    for (const flavor of ['light', 'dark'] as const) {
      expect(poiBadgeTint(categoryColors.education, flavor)).toEqual(poiBadgeColors('education', flavor, categoryColors))
    }
  })

  test('fall back to the default category', () => {
    expect(poiBadgeColors('unknown', 'light')).toEqual(poiBadgeColors('default', 'light'))
  })
})

describe('pond labels', () => {
  const pond = layers.find(l => l.id === 'Pond labels')
  const shows = (zoom: number, properties: Record<string, unknown>) =>
    featureFilter(pond.filter, 'layers[0].filter').filter({ zoom }, { type: 1, properties } as any)
  const named = { class: 'lake', name: 'Brownie Lake' }

  test('names a pond once the name fits across and down it', () => {
    expect(shows(14, { ...named, room_x: 60, room_y: 40 })).toBe(false)
    expect(shows(16, { ...named, room_x: 60, room_y: 40 })).toBe(true)
  })

  test('keeps the name out of a lake too narrow for a line of text', () => {
    expect(shows(14, { ...named, room_x: 400, room_y: 8 })).toBe(false)
  })

  test('names every pond in tiles that carry no measure', () => {
    expect(shows(14, named)).toBe(true)
  })
})
