import type { Place } from '../../../server/src/types/place.types'
import type { MultimodalTripResponse } from '../../../server/src/types/trip.types'
import type { Serialized } from '../../../server/src/types/wire.types'
import { SEARCH_QUERIES } from './locations'
import { shiftTimes } from './time'

type Trips = Serialized<MultimodalTripResponse>

type Recorded<T> = Record<string, T>
const load = async <T>(name: string): Promise<T> => Bun.file(new URL(`../recorded/${name}`, import.meta.url)).json()

const places = await load<Recorded<{ place: Place; related: Record<string, unknown> }>>('places.json')
const searches = await load<Recorded<unknown>>('search.json')
const trips = await load<Recorded<Trips>>('directions.json')

export const recordedPlace = (osmId: string): Place | undefined => places[osmId]?.place
export const recordedRelated = (osmId: string, strategy: string) => places[osmId]?.related[strategy]
export const allPlaces = () => Object.values(places).map((entry) => entry.place)

export function recordedSearch(query: string) {
  const key = SEARCH_QUERIES.find((known) => query.toLowerCase().includes(known))
  return key ? searches[key] : undefined
}

/** A recorded plan with its times moved so the earliest trip leaves in 4 minutes. */
export function recordedTrips(mode: string): Trips {
  const response = trips[mode] ?? trips.multi
  const starts = response.trips.map((option) => Date.parse(option.trip.earliestStartTime))
  const offset = starts.length ? Date.now() + 4 * 60_000 - Math.min(...starts) : 0
  return shiftTimes(response, offset)
}

export const placeCenter = (place: Place) => place.geometry.value.center
