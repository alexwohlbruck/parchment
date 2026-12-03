import { describe, it, expect } from 'vitest'
import { sourceDataKey } from './bounds'
import { createLayerDraft } from './draft'

describe('sourceDataKey', () => {
  it('changes when the data changes', () => {
    const a = createLayerDraft('raster')
    a.source.tiles = ['https://a/{z}/{x}/{y}.png']
    const b = { ...a.source, tiles: ['https://b/{z}/{x}/{y}.png'] }

    expect(sourceDataKey(a.source)).not.toBe(sourceDataKey(b))
  })

  it('ignores everything that only affects how the data is drawn', () => {
    const draft = createLayerDraft('raster')
    draft.source.tiles = ['https://a/{z}/{x}/{y}.png']
    const restyled = {
      ...draft.source,
      attribution: '© Someone',
      minzoom: 4,
      tileSize: 512,
    }

    expect(sourceDataKey(restyled)).toBe(sourceDataKey(draft.source))
  })
})
