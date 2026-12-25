/**
 * Refreshes `recorded/` from production's public, signed-out endpoints: real place details, search results and trip
 * plans, so the fixtures keep the live API's shape. Run by hand when the API changes:
 *
 *   bun scripts/native-test-server/record.ts
 */
import { UPSTREAM } from './upstream'
import { HOME, PLACE_IDS, SEARCH_QUERIES, TRIP_MODES, WORK } from './fixtures/locations'

const OUT = new URL('./recorded/', import.meta.url)
const headers = { 'user-agent': 'parchment-native-test-server', 'accept-language': 'en-US' }

async function json(path: string, init?: RequestInit): Promise<any> {
  const res = await fetch(UPSTREAM + path, { ...init, headers: { ...headers, ...init?.headers } })
  if (!res.ok) throw new Error(`${path}: ${res.status}`)
  return res.json()
}

const write = (name: string, value: unknown) => Bun.write(new URL(name, OUT), JSON.stringify(value))

/** Time-zone boundaries are areas in OSM, but "Located in" should list only places. */
const isTimeZone = (parent: { name?: string }) => /\btime ?zone\b/i.test(parent.name ?? '')

async function recordPlace(id: string) {
  const place = await json(`/places/details?source=osm&id=${encodeURIComponent(id)}`)
  const related: Record<string, unknown> = {}
  for (const widget of place.widgets ?? []) {
    if (widget.type !== 'related_places') continue
    const query = new URLSearchParams(widget.params).toString()
    const data = await json(`/places/widgets/related_places?${query}`)
    const value = data?.data?.value
    if (value?.parents) value.parents = value.parents.filter((parent: { name?: string }) => !isTimeZone(parent))
    related[widget.params.strategy] = data
  }
  return { place, related }
}

const places = Object.fromEntries(await Promise.all(PLACE_IDS.map(async (id) => [id, await recordPlace(id)])))
await write('places.json', places)

const near = `lat=${WORK.lat}&lng=${WORK.lng}`
const searches = Object.fromEntries(
  await Promise.all(SEARCH_QUERIES.map(async (q) => [q, await json(`/search?q=${encodeURIComponent(q)}&${near}`)])),
)
await write('search.json', searches)

const waypoints = [
  { location: HOME, type: 'origin', label: 'Home' },
  { location: WORK, type: 'destination', label: 'Discovery Place Science' },
]
const trips = Object.fromEntries(
  await Promise.all(
    TRIP_MODES.map(async (selectedMode) => [
      selectedMode,
      await json('/directions', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ waypoints, selectedMode }),
      }),
    ]),
  ),
)
await write('directions.json', trips)
console.log(`Recorded ${PLACE_IDS.length} places, ${SEARCH_QUERIES.length} searches and ${TRIP_MODES.length} trip plans`)
