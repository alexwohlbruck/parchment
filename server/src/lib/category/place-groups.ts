import type { PlaceCategory } from '../../types/place.types'
import type { CategoryResult } from '../../types/search.types'
import type { TagSet } from './place-attributes'
import type enUS from '../i18n/locales/en-US.json'
import { CUISINE_GROUPS } from './cuisine-groups'

/**
 * Kinds of place that answer the same need without sharing an OSM tag:
 * benches, picnic tables and bleachers are all somewhere to sit. Searching a
 * group browses every member at once.
 *
 * A member is a category id (a schema preset or a place attribute) or a raw tag
 * set for places that carry the thing as a tag rather than being mapped as it.
 */
export interface PlaceGroup {
  id: string
  nameKey: keyof typeof enUS.placeGroups
  icon: string
  category: PlaceCategory
  members: Array<string | TagSet>
  aliases: string[]
  /** A member preset the group stands in for in search, so one name doesn't show twice. */
  replaces?: string
}

export const PLACE_GROUPS: PlaceGroup[] = [
  {
    id: 'group/restrooms',
    nameKey: 'restrooms',
    icon: 'Toilet',
    category: 'commercial_services',
    replaces: 'amenity/toilets',
    members: ['amenity/toilets', { toilets: 'yes' }],
    aliases: ['bathrooms', 'toilets', 'public restroom', 'public bathroom'],
  },
  {
    id: 'group/seating',
    nameKey: 'seating',
    icon: 'Armchair',
    category: 'park',
    members: [
      'amenity/bench', 'leisure/picnic_table', 'tourism/picnic_site',
      'amenity/shelter/picnic_shelter', 'leisure/outdoor_seating',
      'leisure/bleachers', 'amenity/lounger',
    ],
    aliases: ['seats', 'place to sit', 'somewhere to sit', 'sit down', 'benches', 'picnic'],
  },
  {
    id: 'group/pet_facilities',
    nameKey: 'petFacilities',
    icon: 'PawPrint',
    category: 'park',
    members: [
      'leisure/dog_park', 'amenity/dog_toilet',
      'amenity/vending_machine/excrement_bags', 'amenity/waste/dog_excrement',
    ],
    aliases: [
      'dog facilities', 'pet area', 'pet relief', 'dog relief area', 'poop bags',
      'dog bags', 'dog poop', 'dog waste', 'dog bin',
    ],
  },
  {
    id: 'group/trash_and_recycling',
    nameKey: 'trashAndRecycling',
    icon: 'Trash2',
    category: 'commercial_services',
    members: ['amenity/waste_basket', 'amenity/waste_disposal', { amenity: 'recycling' }],
    aliases: ['trash', 'garbage', 'rubbish', 'litter', 'waste', 'bins', 'recycling', 'dumpsters'],
  },
  {
    id: 'group/swimming',
    nameKey: 'swimming',
    icon: 'Waves',
    category: 'sport_and_leisure',
    members: [
      'natural/beach', 'leisure/swimming_pool', 'leisure/sports_centre/swimming',
      'leisure/water_park', 'leisure/swimming_area', 'leisure/bathing_place',
      { swimming_pool: 'yes' },
    ],
    aliases: ['swim', 'place to swim', 'swimming spot', 'aquatic center', 'aquatics center', 'natatorium'],
  },
  {
    id: 'group/atms',
    nameKey: 'atms',
    icon: 'Banknote',
    category: 'commercial_services',
    replaces: 'amenity/atm',
    members: ['amenity/atm', { atm: 'yes' }],
    aliases: ['atms', 'atm', 'cash'],
  },
  {
    id: 'group/drinking_water',
    nameKey: 'drinkingWater',
    icon: 'GlassWater',
    category: 'park',
    replaces: 'amenity/drinking_water',
    members: [
      'amenity/drinking_water', 'amenity/water_point',
      { drinking_water: 'yes' }, { 'drinking_water:refill': 'yes' },
    ],
    aliases: ['water refill', 'refill station', 'bottle refill', 'refill my bottle'],
  },
  {
    id: 'group/showers',
    nameKey: 'showers',
    icon: 'ShowerHead',
    category: 'commercial_services',
    replaces: 'amenity/shower',
    members: ['amenity/shower', { shower: 'yes' }, { shower: 'hot' }],
    aliases: ['showers', 'public shower', 'hot shower'],
  },
  {
    id: 'group/air_pumps',
    nameKey: 'airPumps',
    icon: 'Wind',
    category: 'commercial_services',
    replaces: 'amenity/compressed_air',
    members: ['amenity/compressed_air', { compressed_air: 'yes' }],
    aliases: ['air pump', 'tire air', 'tyre air', 'tire inflation', 'fill tires', 'air for tires'],
  },
  {
    id: 'group/bike_repair',
    nameKey: 'bikeRepair',
    icon: 'Wrench',
    category: 'commercial_services',
    replaces: 'amenity/bicycle_repair_station',
    members: [
      'amenity/bicycle_repair_station', 'shop/bicycle',
      { 'service:bicycle:repair': 'yes' }, { 'service:bicycle:pump': 'yes' },
    ],
    aliases: ['bike repair', 'bicycle repair', 'bike pump', 'bicycle pump', 'fix my bike'],
  },
  {
    id: 'group/car_washes',
    nameKey: 'carWashes',
    icon: 'SprayCan',
    category: 'commercial_services',
    replaces: 'amenity/car_wash',
    members: ['amenity/car_wash', { car_wash: 'yes' }],
    aliases: ['car washes', 'wash my car'],
  },
  {
    id: 'group/dump_stations',
    nameKey: 'dumpStations',
    icon: 'Caravan',
    category: 'commercial_services',
    replaces: 'amenity/sanitary_dump_station',
    members: [
      'amenity/sanitary_dump_station', 'waterway/sanitary_dump_station',
      { sanitary_dump_station: 'yes' }, { sanitary_dump_station: 'customers' },
    ],
    aliases: ['dump station', 'rv dump', 'sani dump', 'black water dump', 'pump out', 'pumpout'],
  },
  {
    id: 'group/grills',
    nameKey: 'grills',
    icon: 'Flame',
    category: 'park',
    replaces: 'amenity/bbq',
    members: ['amenity/bbq', { bbq: 'yes' }],
    aliases: ['public grill', 'grill', 'bbq grill', 'barbecue grill', 'grill pit'],
  },
  {
    id: 'group/post_offices',
    nameKey: 'postOffices',
    icon: 'Mail',
    category: 'commercial_services',
    replaces: 'amenity/post_office',
    // Shops and counters that sell stamps and take parcels for the postal service.
    members: [
      'amenity/post_office',
      { post_office: 'post_partner' }, { post_office: 'bureau' },
    ],
    aliases: ['post office', 'postal service', 'mail a package', 'send a parcel', 'stamps'],
  },
  {
    id: 'group/currency_exchange',
    nameKey: 'currencyExchange',
    icon: 'Coins',
    category: 'commercial_services',
    replaces: 'amenity/bureau_de_change',
    members: ['amenity/bureau_de_change', { bureau_de_change: 'yes' }, { currency_exchange: 'yes' }],
    aliases: ['exchange money', 'change money', 'bureau de change'],
  },
  {
    id: 'group/ice_cream',
    nameKey: 'iceCream',
    icon: 'IceCreamCone',
    category: 'food_and_drink',
    replaces: 'amenity/ice_cream',
    members: [
      'amenity/ice_cream', { cuisine: 'ice_cream' }, { cuisine: 'frozen_yogurt' }, { ice_cream: 'yes' },
    ],
    aliases: ['ice cream', 'ice cream parlor', 'creamery'],
  },
  {
    id: 'group/playgrounds',
    nameKey: 'playgrounds',
    icon: 'Blocks',
    category: 'park',
    replaces: 'leisure/playground',
    members: ['leisure/playground', { playground: 'yes' }, { kids_area: 'yes' }],
    aliases: ['playground', 'play area', 'kids area', 'play place', 'soft play'],
  },
  {
    id: 'group/defibrillators',
    nameKey: 'defibrillators',
    icon: 'HeartPulse',
    category: 'medical',
    replaces: 'emergency/defibrillator',
    members: ['emergency/defibrillator', { defibrillator: 'yes' }],
    aliases: ['aed', 'defib', 'defibrillator'],
  },
  {
    id: 'group/food',
    nameKey: 'food',
    icon: 'Utensils',
    category: 'food_and_drink',
    // Coffee, dessert and groceries have their own groups.
    members: ['amenity/restaurant', 'amenity/fast_food', 'amenity/food_court'],
    aliases: [
      'food', 'eat', 'somewhere to eat', 'place to eat', 'restaurants', 'grab a bite',
      'meal', 'lunch', 'dinner',
    ],
  },
  {
    id: 'group/groceries',
    nameKey: 'groceries',
    icon: 'ShoppingCart',
    category: 'store',
    members: [
      'shop/supermarket', 'shop/greengrocer', 'shop/convenience', 'amenity/marketplace',
      'shop/farm', 'shop/health_food', 'shop/wholesale', 'shop/frozen_food',
      { shop: 'grocery' }, { shop: 'food' },
    ],
    aliases: [
      'grocery', 'grocery store', 'grocery shopping', 'food shopping', 'buy food',
      'produce', 'fresh produce', 'farmers market', "farmer's market", 'food market',
    ],
  },
  {
    id: 'group/gyms',
    nameKey: 'gyms',
    icon: 'Dumbbell',
    category: 'sport_and_leisure',
    replaces: 'leisure/fitness_centre',
    members: ['leisure/fitness_centre', { leisure: 'sports_centre', sport: 'fitness' }],
    aliases: ['gym', 'fitness', 'workout', 'weights', 'fitness center', 'health club'],
  },
  {
    id: 'group/pharmacies',
    nameKey: 'pharmacies',
    icon: 'Pill',
    category: 'medical',
    replaces: 'amenity/pharmacy',
    members: ['amenity/pharmacy', { healthcare: 'pharmacy' }],
    aliases: ['pharmacy', 'drugstore', 'drug store', 'prescriptions'],
  },
  {
    id: 'group/thrift_stores',
    nameKey: 'thriftStores',
    icon: 'Shirt',
    category: 'store',
    replaces: 'shop/second_hand',
    // second_hand on its own is mostly used-car lots.
    members: [
      'shop/second_hand', 'shop/charity',
      { shop: 'clothes', second_hand: 'only' }, { shop: 'clothes', second_hand: 'yes' },
    ],
    aliases: ['thrift store', 'thrift shop', 'secondhand', 'second hand', 'charity shop', 'op shop', 'used goods'],
  },
  {
    id: 'group/breweries',
    nameKey: 'breweries',
    icon: 'Beer',
    category: 'food_and_drink',
    replaces: 'craft/brewery',
    members: ['craft/brewery', { microbrewery: 'yes' }],
    aliases: ['brewery', 'brewpub', 'microbrewery', 'craft beer', 'taproom'],
  },
  {
    id: 'group/beer_gardens',
    nameKey: 'beerGardens',
    icon: 'Beer',
    category: 'food_and_drink',
    replaces: 'amenity/biergarten',
    members: ['amenity/biergarten', { beer_garden: 'yes' }],
    aliases: ['beer garden', 'biergarten'],
  },
  {
    id: 'group/saunas',
    nameKey: 'saunas',
    icon: 'Heater',
    category: 'sport_and_leisure',
    replaces: 'leisure/sauna',
    members: ['leisure/sauna', { sauna: 'yes' }],
    aliases: ['sauna', 'steam room'],
  },
  {
    id: 'group/karaoke',
    nameKey: 'karaoke',
    icon: 'Mic',
    category: 'arts_and_entertainment',
    replaces: 'amenity/karaoke_box',
    members: ['amenity/karaoke_box', { karaoke: 'yes' }],
    aliases: ['karaoke bar', 'karaoke night', 'sing'],
  },
  {
    id: 'group/bike_rental',
    nameKey: 'bikeRental',
    icon: 'Bike',
    category: 'commercial_services',
    replaces: 'amenity/bicycle_rental',
    members: ['amenity/bicycle_rental', { 'service:bicycle:rental': 'yes' }],
    aliases: ['bike rental', 'bicycle rental', 'rent a bike', 'bike share', 'e-bike rental'],
  },
  {
    id: 'group/trails',
    nameKey: 'trails',
    icon: 'Mountain',
    category: 'park',
    members: ['highway/trailhead', 'type/route/hiking', 'type/route/foot'],
    aliases: ['trail', 'hiking', 'hike', 'hiking trail', 'trailhead', 'walking trail', 'footpath'],
  },
  ...CUISINE_GROUPS,
]

const groupsById = new Map(PLACE_GROUPS.map((g) => [g.id, g]))

export function getPlaceGroup(id: string): PlaceGroup | undefined {
  return groupsById.get(id)
}

export function isPlaceGroup(id: string): boolean {
  return groupsById.has(id)
}

/**
 * The tie-break search adds for a short name. A group gets the most, so it
 * leads a member matching the query just as well: "garbage" opens every bin
 * before trash cans alone.
 */
export function nameLengthBonus(category: Pick<CategoryResult, 'id' | 'name'>): number {
  return isPlaceGroup(category.id) ? 50 : Math.max(0, 50 - category.name.length)
}

const replacedPresets = new Set(PLACE_GROUPS.flatMap((g) => g.replaces ?? []))

/** Leaves out presets a group answers for, keeping the rest in order. */
export function withoutReplacedPresets<T extends { category: Pick<CategoryResult, 'id'> }>(
  matches: T[],
): T[] {
  return matches.filter((m) => !replacedPresets.has(m.category.id))
}
