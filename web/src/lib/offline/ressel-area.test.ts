import { describe, expect, it } from 'vitest'
import type { ResselSource } from '@/types/ressel.types'
import { onlyLayers, resselSources, savedTileFor } from './ressel-area'

const ROOT = 'https://api.test/proxy/barrelman'
const text = (s: string) => new TextEncoder().encode(s)

/** A layer of a vector tile: its name after a version, then something to tell it by. */
function layer(name: string, content: string, number = 3) {
  const body = [0x78, 2, 0x0a, name.length, ...text(name), 0x12, content.length, ...text(content)]
  return [(number << 3) | 2, body.length, ...body]
}

describe('what an area saves for Ressel', () => {
  it('adds only the tiles no other source holds, at the addresses the engine asks for', () => {
    expect(resselSources(ROOT).map(s => [s.tiles[0].replace(ROOT, ''), s.minzoom, s.maxzoom, !!s.gentle])).toEqual([
      ['/land_cover/{z}/{x}/{y}', 0, 8, false],
      ['/stairs/{z}/{x}/{y}', 14, 14, false],
      ['/osm_roads/{z}/{x}/{y}', 15, 15, false],
      ['/street_furniture,sport_pitches/{z}/{x}/{y}', 17, 17, true],
    ])
  })

  it('finds the basemap and the landmarks under the addresses they are saved at', () => {
    expect(savedTileFor(ROOT, `${ROOT}/basemap/14/4513/6469`)).toEqual([{ urls: [`${ROOT}/basemap/14/4513/6469?v=1`] }])
    expect(savedTileFor(ROOT, `${ROOT}/landmarks/14/4513/6469`)).toEqual([{ urls: [`${ROOT}/landmarks/14/4513/6469?v=1`] }])
  })

  it('finds buildings and trees in the detail tile, saved with the bridge decks or without', () => {
    const [{ urls, layers }] = savedTileFor(ROOT, `${ROOT}/street_trees,tree_rows/16/18053/25878`)
    expect(layers).toEqual(['street_trees', 'tree_rows'])
    expect(urls).toHaveLength(2)
    expect(urls.every(url => url.startsWith(`${ROOT}/detail/16/18053/25878?`))).toBe(true)
    expect(urls.map(url => url.includes('decks=1'))).toEqual([false, true])
  })

  it('puts a tile together from every place that holds a part of it', () => {
    const places = (path: string) => savedTileFor(ROOT, `${ROOT}/${path}`).map(({ urls, layers }) => [urls[0].slice(ROOT.length + 1).split('?')[0], layers])
    expect(places('woods,sport_pitches,stairs/14/1/2')).toEqual([['stairs/14/1/2', undefined], ['detail/14/1/2', ['woods', 'sport_pitches']]])
    expect(places('aboriginal_land_areas,aboriginal_land_labels,neighbourhood_labels/11/1/2')).toEqual([
      ['aboriginal_lands/11/1/2', undefined],
      ['neighbourhood_labels/11/1/2', undefined],
    ])
    expect(places('neighbourhood_labels,ski_features,parking_areas/13/1/2')).toEqual([
      ['neighbourhood_labels/13/1/2', undefined],
      ['detail/13/1/2', ['ski_features', 'parking_areas']],
    ])
  })

  it('also saves a set only a newer engine draws from, at its own address', () => {
    const source = (name: string, part: ResselSource['part'], minZoom: number, maxZoom: number) => ({ name, part, minZoom, maxZoom })
    const today = [
      source('basemap', 'map', 0, 14),
      source('buildings_3d', 'buildings', 14, 16),
      source('land_cover', 'map', 0, 8),
      source('terrain', 'terrain', 0, 14),
      source('osm_roads', 'streets', 15, 15),
      source('landmarks', 'objects', 12, 14),
      source('woods,object_areas,sport_pitches,parking_areas,golf_features,stairs', 'objects', 14, 14),
      source('street_trees,tree_rows,object_lines,road_glyphs,bridge_decks,coaster_tracks', 'objects', 16, 16),
      source('street_furniture,sport_pitches', 'objects', 17, 17),
      source('imagery/0', 'laid', 0, 19),
    ]
    expect(resselSources(ROOT, today)).toEqual(resselSources(ROOT))
    const more = resselSources(ROOT, [...today, source('street_trees,fountains', 'objects', 16, 16), source('street_trees', 'objects', 17, 17)])
    expect(more.slice(resselSources(ROOT).length)).toEqual([
      { kind: 'vector', tiles: [`${ROOT}/street_trees,fountains/{z}/{x}/{y}`], minzoom: 16, maxzoom: 16, gentle: false },
      { kind: 'vector', tiles: [`${ROOT}/street_trees/{z}/{x}/{y}`], minzoom: 17, maxzoom: 17, gentle: true },
    ])
  })

  it('leaves alone what is saved as asked for, or not at all', () => {
    for (const path of ['osm_roads/15/9026/12938', 'land_cover/3/1/2', 'street_furniture,sport_pitches/17/1/2', 'objects/models', 'landmarks/models/a.glb']) {
      expect(savedTileFor(ROOT, `${ROOT}/${path}`)).toEqual([])
    }
    expect(savedTileFor(ROOT, 'https://elsewhere.test/basemap/1/2/3')).toEqual([])
  })
})

describe('onlyLayers', () => {
  const [buildings, parking, trees] = [layer('buildings_3d', 'b'), layer('parking_areas', 'p'), layer('street_trees', 't')]
  const decks = layer('buildings_3d', 'mesh', 9)

  it('keeps the named layers as they are, and nothing else', () => {
    const tile = Uint8Array.from([...buildings, ...parking, ...decks, ...trees])
    expect([...onlyLayers(tile, ['street_trees', 'buildings_3d', 'stairs'])]).toEqual([...buildings, ...trees])
    expect(onlyLayers(tile, ['woods'])).toHaveLength(0)
    expect(onlyLayers(new Uint8Array(), ['woods'])).toHaveLength(0)
  })

  it('reads layers longer than one byte can say', () => {
    const long = text('x'.repeat(300))
    const body = [0x0a, 5, ...text('woods'), 0x12, 0xac, 0x02, ...long]
    const big = [0x1a, (body.length & 127) | 128, body.length >> 7, ...body]
    expect([...onlyLayers(Uint8Array.from([...parking, ...big]), ['woods'])]).toEqual(big)
  })
})
