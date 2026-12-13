import { logger } from '../../lib/logger'
import { labelFromPlaces, matchSavedPlace, type SavedPlace, type StopLabel } from '../../lib/location/stop-name'
import type { FrequentType } from '../../schema/library.schema'
import type { LocationHistory, LocationHistoryStop } from '../../types/location-history.types'
import { getBookmarks } from '../library/bookmarks.service'
import { placesAt } from './timeline-places.service'

const BUDGET_MS = 6_000
const CONCURRENCY = 6

/** How Home, Work and School read in the caller's language. */
export type FrequentLabels = Partial<Record<FrequentType, string>>

async function labelStop(stop: LocationHistoryStop, saved: SavedPlace[]): Promise<StopLabel | null> {
  const near = matchSavedPlace(stop.coordinate, saved)
  if (near) return { kind: 'saved', place: near }
  const places = await placesAt(stop.coordinate)
  const inside = matchSavedPlace(stop.coordinate, saved, places)
  if (inside) return { kind: 'saved', place: inside }
  return labelFromPlaces(stop.coordinate, places, { duration: stop.duration })
}

function apply(stop: LocationHistoryStop, label: StopLabel, frequentLabels: FrequentLabels) {
  if (label.kind === 'saved') {
    const { place } = label
    stop.name = (place.frequentType && frequentLabels[place.frequentType]) || place.name
    stop.bookmarkId = place.id
    return
  }
  stop.name = label.name
  if (label.locality) stop.address = { formatted: label.locality }
}

/**
 * Renames each stay by where the user was: their saved place, the place they were inside,
 * or the street address. A stay not settled within the budget keeps the tracker's name.
 */
export async function nameStops(
  userId: string,
  history: LocationHistory,
  frequentLabels: FrequentLabels,
): Promise<LocationHistory> {
  const stops = history.entries.filter((e): e is LocationHistoryStop => e.type === 'stop')
  if (stops.length === 0) return history

  const saved: SavedPlace[] = await getBookmarks(userId).catch(() => [])
  const labels = new Map<LocationHistoryStop, StopLabel>()
  const queue = [...stops]
  const worker = async () => {
    for (let stop = queue.shift(); stop; stop = queue.shift()) {
      try {
        const label = await labelStop(stop, saved)
        if (label) labels.set(stop, label)
      } catch (err: any) {
        logger.debug({ err: { message: err?.message } }, 'stop naming failed')
      }
    }
  }
  const work = Promise.all(Array.from({ length: CONCURRENCY }, worker))
  let timer: ReturnType<typeof setTimeout> | undefined
  await Promise.race([work, new Promise((resolve) => (timer = setTimeout(resolve, BUDGET_MS)))])
  clearTimeout(timer)

  for (const [stop, label] of labels) apply(stop, label, frequentLabels)
  return history
}
