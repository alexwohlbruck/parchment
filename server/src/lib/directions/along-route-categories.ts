import type { RerouteMode } from '../../types/reroute.types'

/** Category ids search resolves, keyed by their short chip label in the `alongRoute` locale namespace. */
export const ALONG_ROUTE_LABELS = {
  'amenity/fuel': 'gas',
  'amenity/charging_station': 'evCharging',
  'group/coffee_shop': 'coffee',
  'group/food': 'food',
  'group/restrooms': 'restrooms',
  'amenity/parking': 'parking',
  'group/drinking_water': 'water',
  'group/bike_repair': 'bikeRepair',
} as const

export type AlongRouteCategoryId = keyof typeof ALONG_ROUTE_LABELS

/** What people look for mid-trip, by way of travelling. */
export const ALONG_ROUTE_CATEGORIES: Record<RerouteMode, AlongRouteCategoryId[]> = {
  driving: [
    'amenity/fuel', 'amenity/charging_station', 'group/coffee_shop', 'group/food',
    'group/restrooms', 'amenity/parking',
  ],
  cycling: ['group/coffee_shop', 'group/drinking_water', 'group/bike_repair', 'group/food', 'group/restrooms'],
  walking: ['group/coffee_shop', 'group/food', 'group/restrooms', 'group/drinking_water'],
}
