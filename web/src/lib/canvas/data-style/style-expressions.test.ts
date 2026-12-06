import { describe, expect, it } from 'vitest'
import { colorExpression, filterExpression, radiusExpression } from './style-expressions'

const present = (p: string) => ['all', ['has', p], ['!=', ['to-string', ['get', p]], '']]

describe('colorExpression', () => {
  it('matches each category and falls back to Other', () => {
    expect(
      colorExpression({
        kind: 'category',
        property: 'type',
        palette: 'default',
        categories: [
          { value: 'bar', color: '#111111' },
          { value: 'cafe', color: 'iris' },
        ],
        otherColor: '#999999',
      }, c => (c === 'iris' ? '#5b5bd6' : c)),
    ).toEqual(['match', ['to-string', ['get', 'type']], 'bar', '#111111', 'cafe', '#5b5bd6', '#999999'])
  })

  it('steps through the class thresholds, greying missing values', () => {
    expect(
      colorExpression({
        kind: 'value',
        property: 'pop',
        ramp: 'blues',
        method: 'quantile',
        breaks: [0, 10, 100, 1000],
        colors: ['#a', '#b', '#c'],
      }),
    ).toEqual([
      'case',
      present('pop'),
      ['step', ['to-number', ['get', 'pop'], 0], '#a', 10, '#b', 100, '#c'],
      '#a1a1aa',
    ])
  })

  it('draws a single class as a flat colour', () => {
    expect(
      colorExpression({ kind: 'value', property: 'p', ramp: 'blues', method: 'equal', breaks: [5, 5], colors: ['#a'] }),
    ).toBe('#a')
  })
})

describe('radiusExpression', () => {
  it('interpolates on the square root so area tracks the value', () => {
    const expression = radiusExpression({ property: 'n', domain: [0, 100], range: [4, 24] }) as unknown[]
    expect(expression[2]).toEqual([
      'interpolate',
      ['linear'],
      ['sqrt', ['max', 0, ['to-number', ['get', 'n'], 0]]],
      0,
      4,
      10,
      24,
    ])
  })

  it('is a constant when the data has no spread', () => {
    expect(radiusExpression({ property: 'n', domain: [3, 3], range: [4, 24] })).toBe(4)
  })
})

describe('filterExpression', () => {
  it('bounds a numeric range on whichever ends are set', () => {
    expect(filterExpression({ kind: 'range', property: 'pop', min: 10, max: null })).toEqual([
      'all',
      present('pop'),
      ['>=', ['to-number', ['get', 'pop'], 0], 10],
    ])
  })

  it('includes or excludes listed categories', () => {
    const member = ['in', ['to-string', ['get', 'k']], ['literal', ['a']]]
    expect(filterExpression({ kind: 'category', property: 'k', mode: 'include', values: ['a'] })).toEqual(member)
    expect(filterExpression({ kind: 'category', property: 'k', mode: 'exclude', values: ['a'] })).toEqual(['!', member])
  })

  it('is absent until it would exclude something', () => {
    expect(filterExpression(null)).toBeNull()
    expect(filterExpression({ kind: 'range', property: 'p' })).toBeNull()
    expect(filterExpression({ kind: 'category', property: 'k', mode: 'include', values: [] })).toBeNull()
  })
})
