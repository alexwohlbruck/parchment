import { describe, expect, it } from 'vitest'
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
      ['/osm_roads/{z}/{x}/{y}', 15, 15, false],
      ['/street_furniture,sport_pitches/{z}/{x}/{y}', 17, 17, true],
    ])
  })

  it('finds the basemap and the landmarks under the addresses they are saved at', () => {
    expect(savedTileFor(ROOT, `${ROOT}/basemap/14/4513/6469`)).toEqual({ urls: [`${ROOT}/basemap/14/4513/6469?v=1`] })
    expect(savedTileFor(ROOT, `${ROOT}/landmarks/14/4513/6469`)?.urls).toEqual([`${ROOT}/landmarks/14/4513/6469?v=1`])
  })

  it('finds buildings and trees in the detail tile, saved with the bridge decks or without', () => {
    const { urls, layers } = savedTileFor(ROOT, `${ROOT}/street_trees,tree_rows/16/18053/25878`)!
    expect(layers).toEqual(['street_trees', 'tree_rows'])
    expect(urls).toHaveLength(2)
    expect(urls.every(url => url.startsWith(`${ROOT}/detail/16/18053/25878?`))).toBe(true)
    expect(urls.map(url => url.includes('decks=1'))).toEqual([false, true])
  })

  it('leaves alone what is saved as asked for, or not at all', () => {
    for (const path of ['osm_roads/15/9026/12938', 'land_cover/3/1/2', 'street_furniture,sport_pitches/17/1/2', 'objects/models', 'landmarks/models/a.glb']) {
      expect(savedTileFor(ROOT, `${ROOT}/${path}`)).toBeNull()
    }
    expect(savedTileFor(ROOT, 'https://elsewhere.test/basemap/1/2/3')).toBeNull()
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
