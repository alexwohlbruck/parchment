import type { RerouteMode } from '../../types/reroute.types'

/** What people look for mid-trip, by way of travelling, as category ids search resolves. */
export const ALONG_ROUTE_CATEGORIES: Record<RerouteMode, string[]> = {
  driving: [
    'amenity/fuel', 'amenity/charging_station', 'group/coffee_shop', 'group/food',
    'group/restrooms', 'amenity/parking',
  ],
  cycling: ['group/coffee_shop', 'group/drinking_water', 'group/bike_repair', 'group/food', 'group/restrooms'],
  walking: ['group/coffee_shop', 'group/food', 'group/restrooms', 'group/drinking_water'],
}
