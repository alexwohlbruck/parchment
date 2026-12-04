import { describe, expect, test } from 'vitest'
import type { Layer } from '@/types/map.types'
import { rewriteProxyTiles } from '@/lib/layers/proxy-tile-urls'

const config = (tiles?: string[]) =>
  ({ id: 'x', type: 'raster', source: { type: 'raster', tiles } }) as unknown as Layer['configuration']

describe('rewriteProxyTiles', () => {
  test('points proxied tiles at the new server and keeps the rest of the config', () => {
    const next = rewriteProxyTiles(
      config(['https://old/proxy/a/{z}', 'https://other/b/{z}']),
      'https://old',
      'https://new',
    )
    expect(next).toMatchObject({
      id: 'x',
      source: {
        type: 'raster',
        tiles: ['https://new/proxy/a/{z}', 'https://other/b/{z}'],
      },
    })
  })

  test('leaves alone tiles that are not proxied through the old server', () => {
    expect(rewriteProxyTiles(config(['https://old/tiles/{z}']), 'https://old', 'https://new')).toBeNull()
    expect(rewriteProxyTiles(config(['https://x/proxy/{z}']), 'https://old', 'https://new')).toBeNull()
    expect(rewriteProxyTiles(config(), 'https://old', 'https://new')).toBeNull()
    expect(
      rewriteProxyTiles({ id: 'x', source: 'composite' } as unknown as Layer['configuration'], 'a', 'b'),
    ).toBeNull()
  })
})
