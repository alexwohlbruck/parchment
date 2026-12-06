import { describe, expect, it } from 'vitest'
import { colorAt, findRamp, heatmapColorExpression, sampleRamp } from './color-ramps'

describe('colorAt', () => {
  it('interpolates between stops', () => {
    expect(colorAt(['#000000', '#ffffff'], 0.5)).toBe('#808080')
    expect(colorAt(['#000000', '#ffffff'], 2)).toBe('#ffffff')
  })
})

describe('sampleRamp', () => {
  it('ends on the darkest stop and skips the palest end of a sequential ramp', () => {
    const blues = findRamp('blues')
    const colors = sampleRamp(blues, 5)
    expect(colors).toHaveLength(5)
    expect(colors[4]).toBe(blues.stops[blues.stops.length - 1])
    expect(colors[0]).not.toBe(blues.stops[0])
  })

  it('spans a diverging ramp end to end, neutral in the middle', () => {
    const ramp = findRamp('blue-red')
    expect(sampleRamp(ramp, 3)).toEqual([ramp.stops[0], ramp.stops[4], ramp.stops[8]])
  })
})

describe('heatmapColorExpression', () => {
  it('keeps the original ramp by default', () => {
    expect(heatmapColorExpression(undefined)).toEqual([
      'interpolate', ['linear'], ['heatmap-density'],
      0, 'rgba(0,0,0,0)',
      0.2, 'rgba(59,130,246,0.5)',
      0.4, 'rgba(16,185,129,0.6)',
      0.6, 'rgba(250,204,21,0.7)',
      0.8, 'rgba(249,115,22,0.8)',
      1, 'rgba(239,68,68,0.9)',
    ])
  })
})
