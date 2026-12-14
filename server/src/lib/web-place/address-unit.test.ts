import { describe, expect, test } from 'bun:test'
import { buildingAround, floorLevel, mappedStoreys, streetParts, suiteFloor } from './address-unit'

describe('streetParts', () => {
  test.each([
    ['112 S Tryon St STE 650', { street: '112 S Tryon St', unit: '650' }],
    ['112 S Tryon St, Suite 650', { street: '112 S Tryon St', unit: '650' }],
    ['410 Main Street #2B', { street: '410 Main Street', unit: '2B' }],
    ['1 World Trade Center, 64th Floor', { street: '1 World Trade Center', floor: '64' }],
    ['200 Park Ave Fl 3 Ste 310', { street: '200 Park Ave', unit: '310', floor: '3' }],
    ['55 Water St Unit A', { street: '55 Water St', unit: 'A' }],
    ['123 Main Street', { street: '123 Main Street' }],
    ['Suite 4', { street: 'Suite 4' }],
  ])('%s', (line, parts) => {
    expect(streetParts(line)).toEqual(parts)
  })
})

test('suiteFloor reads the floor off a North American suite number', () => {
  expect([suiteFloor('650'), suiteFloor('1210'), suiteFloor('12'), suiteFloor('B12'), suiteFloor('050')]).toEqual([
    6,
    12,
    undefined,
    undefined,
    undefined,
  ])
})

test('floorLevel counts from a ground floor of 0', () => {
  expect([floorLevel(6, 'US'), floorLevel(2, 'DE'), floorLevel(3, undefined)]).toEqual(['5', '2', undefined])
})

test('buildingAround takes the smallest building around the point', () => {
  const office = { building: 'office', 'building:levels': '18' }
  expect(buildingAround([{ tags: { landuse: 'commercial' } }, { tags: office }, { tags: { building: 'yes' } }])).toBe(office)
})

test('mappedStoreys reads the levels, else bounds them by height', () => {
  expect([mappedStoreys({ 'building:levels': '18' }), mappedStoreys({ height: '90 m' }), mappedStoreys({ building: 'yes' })]).toEqual([
    18,
    22,
    undefined,
  ])
})
