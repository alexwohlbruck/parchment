import { describe, expect, test } from 'bun:test'
import { alongRouteCategories } from './along-route-categories.service'
import { ALONG_ROUTE_CATEGORIES } from '../../lib/directions/along-route-categories'

describe('alongRouteCategories', () => {
  test.each(['en-US', 'es-ES'] as const)('every option is a real category in %s', (language) => {
    const categories = alongRouteCategories(language)
    for (const mode of ['driving', 'cycling', 'walking'] as const) {
      expect(categories[mode].map(c => c.id)).toEqual(ALONG_ROUTE_CATEGORIES[mode])
      for (const category of categories[mode]) expect(category.iconName).toBeTruthy()
    }
  })

  test('food is a group, named like regular search', () => {
    expect(alongRouteCategories('en-US').driving.find(c => c.id === 'group/food')?.name).toBe('Food')
  })

  test('chips get a short label while the category keeps its search name', () => {
    const fuel = alongRouteCategories('en-US').driving.find(c => c.id === 'amenity/fuel')
    expect(fuel?.shortName).toBe('Gas')
    expect(fuel?.name).not.toBe('Gas')
    expect(alongRouteCategories('en-US').driving.map(c => c.shortName))
      .toEqual(['Gas', 'EV charging', 'Coffee', 'Food', 'Restrooms', 'Parking'])
    expect(alongRouteCategories('en-US').cycling.map(c => c.shortName))
      .toEqual(['Coffee', 'Water', 'Bike repair', 'Food', 'Restrooms'])
  })

  test('short labels are translated', () => {
    const labels = alongRouteCategories('es-ES').driving.map(c => c.shortName)
    expect(labels[0]).toBe('Gasolina')
    expect(labels).not.toContain('Gas')
  })
})

