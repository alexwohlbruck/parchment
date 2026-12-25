// What a saved area holds for the Ressel engine: the few tile sets it has to itself, and
// where to find the rest, which the area holds already under the basemap's own addresses.

import { buildTileUrl, detailTileUrl } from '@/lib/map-style/tile-urls'
import { DETAIL_TILES } from '@/lib/map-style/detail-layers'
import type { OfflineSource } from '@/types/offline.types'

const DETAIL_ZOOMS = { from: 9, to: 16 }

/** The engine's own tile sets, by their path on the tile server. */
const OWN_SETS: { name: string; minzoom: number; maxzoom: number; gentle?: boolean }[] = [
  { name: 'land_cover', minzoom: 0, maxzoom: 8 },
  { name: 'osm_roads', minzoom: 15, maxzoom: 15 },
  // Most of these thousands of tiles are empty.
  { name: 'street_furniture,sport_pitches', minzoom: 17, maxzoom: 17, gentle: true },
]

/** `tileRoot` has no trailing slash. The addresses are the ones the engine asks for. */
export function resselSources(tileRoot: string): OfflineSource[] {
  return OWN_SETS.map(({ name, ...rest }) => ({ kind: 'vector', tiles: [`${tileRoot}/${name}/{z}/{x}/{y}`], ...rest }))
}

export interface SavedTile {
  urls: string[]
  /** The layers to keep of a tile that holds more than was asked for. */
  layers?: string[]
}

/** Where an area saved the tile the engine asks for as `url`, when not under that address. */
export function savedTileFor(tileRoot: string, url: string): SavedTile | null {
  if (!url.startsWith(`${tileRoot}/`)) return null
  const [, name, z, x, y] = url.slice(tileRoot.length + 1).match(/^([^/?]+)\/(\d+)\/(\d+)\/(\d+)$/) ?? []
  if (!name || OWN_SETS.some(set => set.name === name)) return null
  const at = (template: string) => template.replace('{z}', z).replace('{x}', x).replace('{y}', y)
  if (name === 'basemap' || name === 'landmarks') return { urls: [at(buildTileUrl(tileRoot, name))] }
  if (+z < DETAIL_ZOOMS.from || +z > DETAIL_ZOOMS.to) return null
  return {
    urls: [false, true].map(decks => at(detailTileUrl(tileRoot, DETAIL_TILES, decks))),
    layers: name.split(','),
  }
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
