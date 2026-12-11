import { describe, expect, test } from 'vitest'
import { spokenNumber, spokenRoadNumbers } from './road-numbers'

describe('spokenRoadNumbers', () => {
  test('reads interstates digit by pair, as US navigation does', () => {
    expect(spokenRoadNumbers('Take the exit onto I-485 South', 'en-US')).toBe('Take the exit onto I 4 85 South')
    expect(spokenRoadNumbers('Merge onto I 77', 'en-US')).toBe('Merge onto I 77')
    expect(spokenRoadNumbers('Keep left onto I-405', 'en-US')).toBe('Keep left onto I 4 oh 5')
  })

  test('spells US and state route prefixes', () => {
    expect(spokenRoadNumbers('Turn right onto US-74', 'en-US')).toBe('Turn right onto U S 74')
    expect(spokenRoadNumbers('Continue on NC 160', 'en-US')).toBe('Continue on N C 1 60')
  })

  test('says zero in Spanish', () => {
    expect(spokenRoadNumbers('Incorpórate a la I-405', 'es-ES')).toBe('Incorpórate a la I 4 cero 5')
  })

  test('leaves other words and numbers alone', () => {
    expect(spokenRoadNumbers('In 500 feet, turn left onto NE 45th Street', 'en-US')).toBe('In 500 feet, turn left onto NE 45th Street')
    expect(spokenRoadNumbers('Take exit 12B toward XY 300', 'en-US')).toBe('Take exit 12B toward XY 300')
  })
})

describe('spokenNumber', () => {
  test('splits three and four digits into pairs', () => {
    expect(spokenNumber('485', 'oh')).toBe('4 85')
    expect(spokenNumber('1010', 'oh')).toBe('10 10')
    expect(spokenNumber('2005', 'oh')).toBe('20 oh 5')
    expect(spokenNumber('85', 'oh')).toBe('85')
  })
})
