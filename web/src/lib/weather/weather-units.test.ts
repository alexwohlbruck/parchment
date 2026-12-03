import { describe, it, expect } from 'vitest'
import {
  compassPoint,
  displayTemperature,
  displayVisibility,
  displayWindSpeed,
} from './weather-units'

describe('weather units', () => {
  it('rounds Celsius, or converts to Fahrenheit', () => {
    expect(displayTemperature(21.4, false)).toBe(21)
    expect(displayTemperature(21.4, true)).toBe(71)
    expect(displayTemperature(-40, true)).toBe(-40)
    expect(displayTemperature(0, true)).toBe(32)
  })

  it('shows wind in km/h or mph', () => {
    expect(displayWindSpeed(10, false)).toBe(36)
    expect(displayWindSpeed(10, true)).toBe(22)
  })

  it('shows visibility whole from 10 up and to one decimal below', () => {
    expect(displayVisibility(10000, false)).toBe(10)
    expect(displayVisibility(9940, false)).toBe('9.9')
    expect(displayVisibility(16093.4, true)).toBe(10)
    expect(displayVisibility(8000, true)).toBe('5.0')
  })

  it('names the compass point, wrapping back to north', () => {
    expect(compassPoint(1)).toBe('N')
    expect(compassPoint(90)).toBe('E')
    expect(compassPoint(202.5)).toBe('SSW')
    expect(compassPoint(359)).toBe('N')
  })
})
