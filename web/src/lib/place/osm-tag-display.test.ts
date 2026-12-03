import { describe, expect, test } from 'vitest'
import { formatOsmDate, groupOsmTags } from './osm-tag-display'

describe('formatOsmDate', () => {
  test('formats each OSM date precision', () => {
    expect(formatOsmDate('1985')).toBe('1985')
    expect(formatOsmDate('1985-06')).toBe('June 1985')
    expect(formatOsmDate('1985-06-15')).toBe('June 15, 1985')
  })

  test('returns null for anything else', () => {
    expect(formatOsmDate('~1985')).toBeNull()
    expect(formatOsmDate('June 1985')).toBeNull()
  })
})

describe('groupOsmTags', () => {
  test('groups sub-keys under their root and keeps the root value', () => {
    const groups = groupOsmTags({
      payment: 'yes',
      'payment:cash': 'yes',
      'payment:cards': 'no',
    })
    expect(groups).toEqual([
      {
        rootKey: 'payment',
        rootValue: 'yes',
        subtags: [
          { subKey: 'cash', fullKey: 'payment:cash', value: 'yes' },
          { subKey: 'cards', fullKey: 'payment:cards', value: 'no' },
        ],
      },
    ])
  })

  test('orders priority keys first, then alphabetically', () => {
    const groups = groupOsmTags({
      zoo: 'x',
      cuisine: 'pizza',
      atm: 'yes',
      capacity: '10',
    })
    expect(groups.map(g => g.rootKey)).toEqual(['capacity', 'cuisine', 'atm', 'zoo'])
  })
})
