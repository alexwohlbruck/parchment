import { describe, expect, it } from 'vitest'
import { tagDiff } from './tag-diff'

describe('tagDiff', () => {
  it('lists removed, added and changed tags, skipping unchanged ones', () => {
    expect(
      tagDiff({ a: '1', b: '2', c: '3' }, { b: '2', c: '4', d: '5' }),
    ).toEqual([
      { key: 'a', from: '1', to: null },
      { key: 'c', from: '3', to: '4' },
      { key: 'd', from: null, to: '5' },
    ])
  })
})
