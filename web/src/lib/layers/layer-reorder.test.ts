import { describe, expect, test } from 'vitest'
import type { Layer, LayerGroup } from '@/types/map.types'
import { planReorder } from '@/lib/layers/layer-reorder'

const layer = (id: string) => ({ id, groupId: null }) as unknown as Layer
const group = (id: string) => ({ id }) as unknown as LayerGroup

describe('planReorder', () => {
  test('orders owned rows by index and files layers under the parent', () => {
    expect(planReorder([group('g'), layer('a')], 'p')).toEqual({
      userUpdates: [
        { id: 'g', order: 0 },
        { id: 'a', order: 1, groupId: 'p' },
      ],
      stateUpdates: [],
      ownedMoves: [
        { id: 'g', kind: 'group', order: 0 },
        { id: 'a', kind: 'layer', order: 1 },
      ],
    })
  })

  test('templates become state patches keyed by their own parent field', () => {
    expect(
      planReorder([layer('default:roads'), group('default:transit')], null)
        .stateUpdates,
    ).toEqual([
      {
        templateId: 'default:roads',
        type: 'layer',
        patch: { order: 0, groupId: null },
      },
      {
        templateId: 'default:transit',
        type: 'group',
        patch: { order: 1, parentGroupId: null },
      },
    ])
  })

  test('virtual rows are left out without closing the gap they occupy', () => {
    expect(
      planReorder([layer('virtual:saved-places'), layer('a')], null).userUpdates,
    ).toEqual([{ id: 'a', order: 1, groupId: null }])
  })
})
