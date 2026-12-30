import type { Place } from '../../../server/src/types/place.types'
import type { MultimodalTripResponse } from '../../../server/src/types/trip.types'
import type { Serialized } from '../../../server/src/types/wire.types'
import { SEARCH_QUERIES } from './locations'
import { multimodalTrips } from './multimodal'
import { variantPlan, type PlanVariant } from './plan-variants'
import { shiftTimes } from './time'

type Trips = Serialized<MultimodalTripResponse>

type Recorded<T> = Record<string, T>
const load = async <T>(name: string): Promise<T> => Bun.file(new URL(`../recorded/${name}`, import.meta.url)).json()

const places = await load<Recorded<{ place: Place; related: Record<string, unknown> }>>('places.json')
const searches = await load<Recorded<unknown>>('search.json')
let trips = await load<Recorded<Trips>>('directions.json')

export const recordedPlace = (osmId: string): Place | undefined => places[osmId]?.place
export const recordedRelated = (osmId: string, strategy: string) => places[osmId]?.related[strategy]
export const allPlaces = () => Object.values(places).map((entry) => entry.place)

export function recordedSearch(query: string) {
  const key = SEARCH_QUERIES.find((known) => query.toLowerCase().includes(known))
  return key ? searches[key] : undefined
}

/** Plans transit and driving with the trips cut from the recordings that change mode (`--multimodal`). */
export function useMultimodalTrips() {
  trips = multimodalTrips(trips)
}

/** A recorded plan with its times moved so the earliest trip leaves in 4 minutes. */
let planVariant: PlanVariant | undefined

/** `--plan <variant>`: that mixed-mode plan answers its mode in place of the recording. */
export function usePlanVariant(variant: PlanVariant | undefined) {
  planVariant = variant
}

export function recordedTrips(mode: string): Trips {
  const variant = planVariant ? variantPlan(planVariant, trips.transit, trips.driving) : undefined
  const response = (variant?.mode === mode ? (variant.plan as unknown as Trips) : undefined) ?? trips[mode] ?? trips.multi
  const starts = response.trips.map((option) => Date.parse(option.trip.earliestStartTime))
  const offset = starts.length ? Date.now() + 4 * 60_000 - Math.min(...starts) : 0
  return shiftTimes(response, offset)
}

export const placeCenter = (place: Place) => place.geometry.value.center

interface Bounds { north: number; south: number; east: number; west: number }

/** A search result's place, whose amenities are bare values, in the full place's shape. */
function fullPlace(place: Place): Place {
  const amenities = Object.fromEntries(
    Object.entries(place.amenities ?? {}).map(([key, value]) => [
      key,
      typeof value === 'object' && value !== null ? value : { value, sourceId: 'osm', timestamp: place.name.timestamp },
    ]),
  )
  return { ...place, amenities } as Place
}

/** Every recorded place once: the details and the search results. */
function recordedPlaces(): Place[] {
  const fromSearches = Object.values(searches).flatMap((search) =>
    (search as { results: { metadata: { place?: Place } }[] }).results.flatMap((result) => (result.metadata.place ? [fullPlace(result.metadata.place)] : [])),
  )
  return [...new Map([...fromSearches, ...allPlaces()].map((place) => [place.id, place])).values()]
}

/** A recorded place's details, by its `source/id` or by name. */
export function findRecordedPlace(query: { id?: string | null; name?: string | null }): Place | undefined {
  if (query.id) return allPlaces().find((place) => place.id === query.id)
  const name = query.name?.toLowerCase()
  return name ? allPlaces().find((place) => place.name.value?.toLowerCase() === name) : undefined
}

/** A preset holds its own subtypes; a group (`group/coffee_shop`) holds whatever kind or cuisine carries its name. */
function inPreset(place: Place, presetId: string): boolean {
  const own = place.icon?.presetId ?? ''
  if (!presetId.startsWith('group/')) return own === presetId || own.startsWith(`${presetId}/`)
  const name = presetId.slice('group/'.length)
  return own.split('/').includes(name) || place.tags?.cuisine === name
}

/** `POST /search/category` over the recorded places, nearest the viewport's centre first. */
export function recordedCategorySearch(body: { presetId: string; bounds: Bounds; maxResults?: number; offset?: number }) {
  const { presetId, bounds, maxResults = 30, offset = 0 } = body
  const middle = { lat: (bounds.north + bounds.south) / 2, lng: (bounds.east + bounds.west) / 2 }
  const away = (place: Place) => Math.hypot(placeCenter(place).lat - middle.lat, placeCenter(place).lng - middle.lng)
  const matches = recordedPlaces()
    .filter((place) => inPreset(place, presetId))
    .sort((a, b) => away(a) - away(b) || a.id.localeCompare(b.id))
  const results = matches.slice(offset, offset + maxResults)
  return { presetId, results, fieldDefinitions: [], hasMore: offset + results.length < matches.length, executedAt: new Date().toISOString() }
}
