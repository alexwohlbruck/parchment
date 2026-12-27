// What a saved area holds for the Ressel engine: the few tile sets it has to itself, and
// where to find the rest, which the area holds already under the basemap's own addresses.

import { ABORIGINAL_LANDS_TILES } from '@/lib/map-style/aboriginal-lands'
import { CYCLING_WAYS_TILES } from '@/lib/map-style/cycling-layers'
import * as detail from '@/lib/map-style/detail-layers'
import { FIXTURE_TILES } from '@/lib/map-style/fixture-layers'
import { NEIGHBOURHOOD_TILES } from '@/lib/map-style/neighbourhood-labels'
import { ROAD_GLYPH_TILES, ROAD_MARKING_TILES, ROAD_SURFACE_TILES } from '@/lib/map-style/road-markings'
import { SKI_TILES } from '@/lib/map-style/ski-layers'
import { buildTileUrl, detailTileUrl } from '@/lib/map-style/tile-urls'
import { TRACK_TILES } from '@/lib/map-style/track-layers'
import type { OfflineSource } from '@/types/offline.types'
import type { ResselSource } from '@/types/ressel.types'

const DETAIL_ZOOMS = { from: 9, to: 16 }

/** What the server puts into the detail tile. */
const IN_DETAIL = new Set([
  detail.BUILDING_3D_TILES, detail.PARKING_TILES, detail.TREE_TILES, detail.TREE_ROW_TILES, detail.WOOD_TILES,
  detail.COASTER_TRACK_TILES, detail.PITCH_TILES, detail.OBJECT_LINE_TILES, detail.OBJECT_AREA_TILES, detail.GOLF_TILES,
  detail.BRIDGE_DECK_TILES, detail.CAMPUS_TILES, detail.CAMPUS_AREA_TILES, CYCLING_WAYS_TILES, FIXTURE_TILES,
  ROAD_GLYPH_TILES, ROAD_MARKING_TILES, ROAD_SURFACE_TILES, SKI_TILES, TRACK_TILES,
])

/** Tile sets the basemap saves whole under an address of its own, and what is in them. */
const BESIDE: Record<string, string[]> = {
  basemap: ['basemap'],
  [detail.LANDMARK_TILES]: [detail.LANDMARK_TILES],
  [NEIGHBOURHOOD_TILES]: [NEIGHBOURHOOD_TILES],
  [ABORIGINAL_LANDS_TILES]: ['aboriginal_land_areas', 'aboriginal_land_labels'],
}

interface TileSet { name: string; minzoom: number; maxzoom: number; gentle?: boolean }

/** The engine's own tile sets, by their path on the tile server. */
const OWN_SETS: TileSet[] = [
  { name: 'land_cover', minzoom: 0, maxzoom: 8 },
  { name: 'stairs', minzoom: 14, maxzoom: 14 },
  { name: 'osm_roads', minzoom: 15, maxzoom: 15 },
  // Most of these thousands of tiles are empty.
  { name: 'street_furniture,sport_pitches', minzoom: 17, maxzoom: 17, gentle: true },
]

const isOwn = (name: string) => OWN_SETS.some(set => set.name === name)
const besideWith = (layer: string) => Object.keys(BESIDE).find(set => BESIDE[set].includes(layer))

/** Sets a newer engine draws from that nothing here knows of. */
function unknownSets(drawn: readonly ResselSource[]): TileSet[] {
  const known = (layer: string, maxZoom: number) => !!besideWith(layer) || isOwn(layer) || (IN_DETAIL.has(layer) && maxZoom <= DETAIL_ZOOMS.to)
  return drawn
    .filter(({ name, part, maxZoom }) => part !== 'terrain' && part !== 'laid' && !isOwn(name) && !name.split(',').every(layer => known(layer, maxZoom)))
    .map(({ name, minZoom, maxZoom }) => ({ name, minzoom: minZoom, maxzoom: maxZoom, gentle: maxZoom > DETAIL_ZOOMS.to }))
}

/** `tileRoot` has no trailing slash; `drawn` is what a running engine draws from. The addresses are the ones it asks for. */
export function resselSources(tileRoot: string, drawn: readonly ResselSource[] = []): OfflineSource[] {
  return [...OWN_SETS, ...unknownSets(drawn)].map(({ name, ...rest }) => ({ kind: 'vector', tiles: [`${tileRoot}/${name}/{z}/{x}/{y}`], ...rest }))
}

export interface SavedTile {
  /** The first of these that is saved. */
  urls: string[]
  /** The layers to keep of a tile that holds more than was asked for. */
  layers?: string[]
}

/** Where an area saved the parts of the tile the engine asks for as `url`, when not under that address. */
export function savedTileFor(tileRoot: string, url: string): SavedTile[] {
  if (!url.startsWith(`${tileRoot}/`)) return []
  const [, name, z, x, y] = url.slice(tileRoot.length + 1).match(/^([^/?]+)\/(\d+)\/(\d+)\/(\d+)$/) ?? []
  if (!name || isOwn(name)) return []
  const at = (template: string) => template.replace('{z}', z).replace('{x}', x).replace('{y}', y)

  const whole = new Set<string>()
  const layers: string[] = []
  for (const layer of name.split(',')) {
    const beside = besideWith(layer)
    if (beside) whole.add(buildTileUrl(tileRoot, beside))
    else if (isOwn(layer)) whole.add(`${tileRoot}/${layer}/{z}/{x}/{y}`)
    else layers.push(layer)
  }
  const parts: SavedTile[] = [...whole].map(template => ({ urls: [at(template)] }))
  if (layers.length && +z >= DETAIL_ZOOMS.from && +z <= DETAIL_ZOOMS.to) {
    parts.push({ urls: [false, true].map(decks => at(detailTileUrl(tileRoot, detail.DETAIL_TILES, decks))), layers })
  }
  return parts
}

const LAYER_FIELD = 3
const NAME_FIELD = 1
const BYTES = 2

/** A vector tile with only the named layers, copied as they are. */
export function onlyLayers(tile: Uint8Array, names: string[]): Uint8Array<ArrayBuffer> {
  let at = 0
  const varint = () => {
    let value = 0
    let scale = 1
    let byte: number
    do {
      byte = tile[at++] ?? 0
      value += (byte & 127) * scale
      scale *= 128
    } while (byte > 127)
    return value
  }
  /** Moves past one field; `end` is where a field of bytes stops. */
  const field = () => {
    const tag = varint()
    const type = tag & 7
    if (type === BYTES) {
      const length = varint()
      return { number: tag >> 3, start: at, end: at + length }
    }
    const start = at
    if (type === 0) varint()
    else at += type === 1 ? 8 : 4
    return { number: tag >> 3, start, end: at }
  }
  const nameOf = (end: number) => {
    while (at < end) {
      const part = field()
      if (part.number === NAME_FIELD) return new TextDecoder().decode(tile.subarray(part.start, part.end))
      at = part.end
    }
    return ''
  }

  const kept: Uint8Array[] = []
  while (at < tile.length) {
    const from = at
    const layer = field()
    if (layer.number === LAYER_FIELD && names.includes(nameOf(layer.end))) kept.push(tile.subarray(from, layer.end))
    at = layer.end
  }
  const out = new Uint8Array(kept.reduce((sum, part) => sum + part.length, 0))
  let to = 0
  for (const part of kept) {
    out.set(part, to)
    to += part.length
  }
  return out
}
