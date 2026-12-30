import Pbf from 'pbf'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { lngToTileX, latToTileY } from '@/lib/offline/tile-math'
import { fetchRoadGlyphs } from './lane-guidance.service'

const ROOT = 'https://api.test/proxy/barrelman'
const at = { lat: 35.2271, lng: -80.8431 }
const EXTENT = 4096

/** The road glyph tile holding `glyph` in its middle, heading 90. */
function tile(glyph: string): Uint8Array<ArrayBuffer> {
  const pbf = new Pbf()
  pbf.writeMessage(3, (_, layer) => {
    layer.writeVarintField(15, 2)
    layer.writeStringField(1, 'road_glyphs')
    layer.writeMessage(2, (_, feature) => {
      feature.writePackedVarint(2, [0, 0, 1, 1])
      feature.writeVarintField(3, 1)
      feature.writePackedVarint(4, [9, EXTENT, EXTENT])
    }, null)
    layer.writeStringField(3, 'glyph')
    layer.writeStringField(3, 'direction')
    layer.writeMessage(4, (_, value) => value.writeStringField(1, glyph), null)
    layer.writeMessage(4, (_, value) => value.writeVarintField(5, 90), null)
    layer.writeVarintField(5, EXTENT)
  }, null)
  return Uint8Array.from(pbf.finish())
}

const [x, y] = [lngToTileX(at.lng, 16), latToTileY(at.lat, 16)]
const middle = {
  lng: ((x + 0.5) / 2 ** 16) * 360 - 180,
  lat: (Math.atan(Math.sinh(Math.PI * (1 - (2 * (y + 0.5)) / 2 ** 16))) * 180) / Math.PI,
}
const serve = (answer: (url: string) => Response | Promise<Response>) => vi.stubGlobal('fetch', vi.fn(async (url: string) => answer(url)))

afterEach(() => vi.unstubAllGlobals())

describe('fetchRoadGlyphs', () => {
  it('reads the arrows near the turn and no other marks', async () => {
    serve(url => (url === `${ROOT}/road_glyphs/16/${x}/${y}` ? new Response(tile('road-arrow-left')) : new Response(null, { status: 204 })))
    const glyphs = await fetchRoadGlyphs(ROOT, middle)
    expect(glyphs).toHaveLength(1)
    expect(glyphs![0]).toMatchObject({ glyph: 'road-arrow-left', direction: 90 })
    expect(glyphs![0].position.lat).toBeCloseTo(middle.lat, 5)
    expect(glyphs![0].position.lng).toBeCloseTo(middle.lng, 5)

    serve(() => new Response(tile('bike-lane')))
    expect(await fetchRoadGlyphs(ROOT, middle)).toEqual([])
  })

  it('tells no arrows from no answer', async () => {
    serve(() => new Response(new Uint8Array()))
    expect(await fetchRoadGlyphs(ROOT, at)).toEqual([])
    serve(() => new Response(null, { status: 503 }))
    expect(await fetchRoadGlyphs(ROOT, at)).toBeNull()
    serve(() => Promise.reject(new TypeError('Failed to fetch')))
    expect(await fetchRoadGlyphs(ROOT, at)).toBeNull()
  })
})
