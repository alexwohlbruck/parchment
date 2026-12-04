import type { SavedTrip as SavedTripRow } from '@server/schema/saved-trips.schema'
import type { TripOption } from '@/types/directions.types'

/** A trip URL's planning inputs (`wp`, `mode`, `sort`, `depart`, `sig`). */
export type TripRequestQuery = Record<string, string | string[]>

/** What a saved trip holds, sealed end to end. */
export interface SavedTripBody {
  request: TripRequestQuery
  trip: TripOption
}

/** A saved trip as the client holds it, with its envelopes opened. */
export interface SavedTrip
  extends Omit<SavedTripRow, 'createdAt' | 'updatedAt' | 'archivedAt'> {
  createdAt: string
  updatedAt: string
  archivedAt: string | null
  name?: string
  body?: SavedTripBody | null
}
