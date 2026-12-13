import type { BookmarkWithCollections, CollectionForUser, SharedCollection } from '../../../server/src/types/library.types'
import type { Route, RouteMode } from '../../../server/src/schema/routes.schema'
import type { SavedTrip } from '../../../server/src/schema/saved-trips.schema'
import type { CanvasBody } from '../../../server/src/types/canvas.types'
import type { CanvasSummary } from '../../../server/src/services/library/canvases.service'
import type { Place } from '../../../server/src/types/place.types'
import type { Serialized } from '../../../server/src/types/wire.types'
import type { RecentPlaceEntry, RecentSearchEntry } from '../../../web/src/lib/recents/recent-entries'
import {
  encryptCollectionMetadata,
  encryptCollectionPoint,
  encryptRouteMetadata,
  encryptTripBody,
  encryptTripMetadata,
} from '../../../web/src/lib/identity/library-crypto'
import { USER } from '../account'
import { encryptionKey, fixtureSeed } from '../identity'
import { sealCollectionShare } from '../../../web/src/lib/identity/collection-share'
import { FRIENDS, keysOf } from './social'
import { AMELIES, DISCOVERY_PLACE, HOME, OPTIMIST_HALL } from './locations'
import { recordedPlace, recordedSearch, recordedTrips } from './places'
import { daysAgo, minutesAgo } from './time'

type Bookmark = Serialized<BookmarkWithCollections>
type Collection = Serialized<CollectionForUser>

const sealed = { seed: fixtureSeed, userId: USER.id }

function bookmark(id: string, place: Place, collectionIds: string[], extra: Partial<Bookmark> = {}): Bookmark {
  const address = place.address?.value
  return {
    id,
    externalIds: place.externalIds as Record<string, string>,
    name: place.name.value ?? 'Untitled',
    address: address ? [address.street1, address.locality].filter(Boolean).join(', ') : null,
    lat: place.geometry.value.center.lat,
    lng: place.geometry.value.center.lng,
    icon: place.icon?.icon ?? 'marker',
    iconPack: place.icon?.iconPack ?? 'maki',
    iconColor: 'coral',
    frequentType: null,
    userId: USER.id,
    createdAt: daysAgo(40),
    updatedAt: daysAgo(3),
    collectionIds,
    ...extra,
  }
}

function collection(id: string, name: string, icon: string, iconColor: string, description: string | null): Collection {
  return {
    id,
    userId: USER.id,
    isPublic: false,
    isSensitive: false,
    scheme: 'server-key',
    resharingPolicy: 'owner-only',
    publicToken: null,
    publicRole: null,
    name,
    description,
    icon,
    iconPack: 'lucide',
    iconColor,
    metadataEncrypted: null,
    metadataKeyVersion: 1,
    createdAt: daysAgo(60),
    updatedAt: daysAgo(2),
    archivedAt: null,
  }
}

const COFFEE = 'c0ffee00-0000-4000-8000-000000000001'
const MUSEUMS = 'c0ffee00-0000-4000-8000-000000000002'
const NODA = 'c0ffee00-0000-4000-8000-000000000003'

export const collections: Collection[] = [
  collection(COFFEE, 'Coffee to try', 'Coffee', 'amber', 'Roasters and cafés around town'),
  collection(MUSEUMS, 'Rainy day', 'Landmark', 'cobalt', 'Museums for when the weather turns'),
  collection(NODA, 'Weekend in NoDa', 'Heart', 'magenta', null),
]

const DATE_NIGHT = 'c0ffee00-0000-4000-8000-000000000005'

/** A private (`user-e2ee`) collection: its name and places are sealed under the fixture seed's collection key. */
export const privateCollections: Collection[] = [{
  ...collection(DATE_NIGHT, '', 'Heart', 'rose', null),
  scheme: 'user-e2ee',
  name: null,
  icon: null,
  iconPack: null,
  iconColor: null,
  metadataEncrypted: encryptCollectionMetadata({
    metadata: { name: 'Date night', icon: 'Heart', iconPack: 'lucide', iconColor: 'rose' },
    source: { seed: fixtureSeed },
    userId: USER.id,
    collectionId: DATE_NIGHT,
  }),
}]

const PRIVATE_POINTS = [
  { id: 'p0000000-0000-4000-8000-000000000001', name: 'Haberdish', address: '3106 N Davidson St, Charlotte', lat: 35.2483, lng: -80.8051 },
  { id: 'p0000000-0000-4000-8000-000000000002', name: 'Snug Harbor', address: '1228 Gordon St, Charlotte', lat: 35.2203, lng: -80.8131 },
  { id: 'p0000000-0000-4000-8000-000000000003', name: 'Romare Bearden Park', address: '300 S Church St, Charlotte', lat: 35.2268, lng: -80.8484 },
]

export function encryptedPoints(collectionId: string) {
  if (collectionId !== DATE_NIGHT) return []
  return PRIVATE_POINTS.map(({ id, ...place }) => ({
    id,
    encryptedData: encryptCollectionPoint({
      point: { ...place, externalIds: {}, icon: 'heart', iconPack: 'lucide', iconColor: 'rose' },
      pointId: id,
      source: { seed: fixtureSeed },
      ownerUserId: USER.id,
      collectionId,
    }),
    nonce: '',
    createdAt: daysAgo(9),
    updatedAt: daysAgo(9),
  }))
}

const searchPlaces = (query: string): Place[] =>
  ((recordedSearch(query) as { results: { type: string; metadata?: { place?: Place } }[] })?.results ?? [])
    .flatMap((result) => (result.type === 'place' && result.metadata?.place ? [result.metadata.place] : []))

const discovery = recordedPlace(DISCOVERY_PLACE)!
const amelies = recordedPlace(AMELIES)!
const optimist = recordedPlace(OPTIMIST_HALL)!

export const bookmarks: Bookmark[] = [
  bookmark('b0000000-0000-4000-8000-000000000001', amelies, [NODA, COFFEE], { name: 'Home', frequentType: 'home', lat: HOME.lat, lng: HOME.lng, address: '136 East 36th Street, Charlotte', icon: 'house', iconPack: 'lucide' }),
  bookmark('b0000000-0000-4000-8000-000000000002', discovery, [MUSEUMS], { frequentType: 'work', icon: 'briefcase', iconPack: 'lucide' }),
  bookmark('b0000000-0000-4000-8000-000000000003', amelies, [NODA, COFFEE]),
  bookmark('b0000000-0000-4000-8000-000000000004', optimist, [NODA]),
  ...searchPlaces('coffee').slice(0, 4).map((place, i) => bookmark(`b0000000-0000-4000-8000-00000000001${i}`, place, [COFFEE])),
  ...searchPlaces('museum')
    .filter((place) => place.placeType.value === 'Museum')
    .slice(0, 3)
    .map((place, i) => bookmark(`b0000000-0000-4000-8000-00000000002${i}`, place, [MUSEUMS], { iconColor: 'cobalt' })),
]

const SHARED_LUNCH = 'c0ffee00-0000-4000-8000-000000000004'
const MAYA = FRIENDS[0].handle
const MAYA_ID = 'user-1'

/** Maya's lunch spots, shared with this account: her own bookmarks, in a server-key collection. */
const sharedBookmarks: Bookmark[] = [optimist, ...searchPlaces('coffee').slice(4, 6)].map((place, i) =>
  bookmark(`b0000000-0000-4000-8000-00000000003${i}`, place, [SHARED_LUNCH], { userId: MAYA_ID, iconColor: 'emerald' }),
)

export function sharedCollections(): Serialized<SharedCollection>[] {
  const owned = collection(SHARED_LUNCH, 'Lunch near uptown', 'Utensils', 'emerald', 'Where I eat on workdays')
  return [{
    ...owned,
    userId: MAYA_ID,
    role: 'viewer',
    shareEnvelope: sealCollectionShare({
      share: { collectionId: SHARED_LUNCH, scheme: 'server-key' },
      ownerPrivateKey: keysOf(MAYA).encryption.privateKey,
      recipientPublicKey: Uint8Array.from(Buffer.from(encryptionKey, 'base64')),
    }),
    senderHandle: MAYA,
  }]
}

export const frequents = () => bookmarks.filter((b) => b.frequentType).map(({ collectionIds: _, ...rest }) => rest)

export function collectionWithBookmarks(id: string) {
  const shared = sharedCollections().find((c) => c.id === id)
  const found = shared ?? [...collections, ...privateCollections].find((c) => c.id === id)
  if (!found) return null
  return {
    ...found,
    role: shared?.role ?? ('owner' as const),
    bookmarks: [...bookmarks, ...sharedBookmarks].filter((b) => b.collectionIds.includes(id)).map(({ collectionIds: _, ...rest }) => rest),
  }
}

/** A recorded trip's first segment as a saved route: geometry, stats and the leg it rode. */
function routeFrom(id: string, name: string, mode: RouteMode, recordedMode: string, icon: string): Serialized<Route> {
  const segment = recordedTrips(recordedMode).trips[0].trip.segments[0]
  const geometry = (segment.geometry as { lat: number; lng: number }[]).map((p) => [p.lng, p.lat] as [number, number])
  const first = geometry[0]
  const last = geometry[geometry.length - 1]
  return {
    id,
    userId: USER.id,
    mode,
    scheme: 'server-key',
    resharingPolicy: 'owner-only',
    isPublic: false,
    publicToken: null,
    publicRole: null,
    metadataEncrypted: encryptRouteMetadata({ ...sealed, routeId: id, metadata: { name, icon, iconPack: 'lucide', iconColor: 'forest' } }),
    metadataKeyVersion: 1,
    body: {
      name,
      waypoints: [
        { lat: first[1], lng: first[0], name: 'Home' },
        { lat: last[1], lng: last[0], name: 'Discovery Place Science' },
      ],
      geometry,
      segments: [{ mode, geometry, distance: segment.distance, duration: segment.duration }],
      stats: { distance: segment.distance, duration: segment.duration, elevationGain: 38, elevationLoss: 52 },
    },
    distance: segment.distance,
    duration: segment.duration,
    elevationGain: 38,
    elevationLoss: 52,
    bodyEncrypted: null,
    bodyNonce: null,
    archivedAt: null,
    createdAt: daysAgo(21),
    updatedAt: daysAgo(5),
  }
}

export const routes = () => [
  routeFrom('a0000000-0000-4000-8000-000000000001', 'Ride to work', 'cycling', 'biking', 'Bike'),
  routeFrom('a0000000-0000-4000-8000-000000000002', 'Long walk uptown', 'walking', 'walking', 'Footprints'),
  routeFrom('a0000000-0000-4000-8000-000000000003', 'Back way uptown', 'driving', 'driving', 'Car'),
]

const CANVAS = 'ca000000-0000-4000-8000-000000000001'
const canvasBody: CanvasBody = {
  layers: [
    { id: 'l-coffee', kind: 'collection', collectionId: COFFEE, visible: true, name: 'Coffee to try', icon: 'Coffee', iconColor: 'amber' },
    { id: 'l-ride', kind: 'route', routeId: 'a0000000-0000-4000-8000-000000000001', visible: true, color: '#2f9e44' },
  ],
  camera: { center: [-80.826, 35.24], zoom: 13 },
}

export const canvases = (): (Serialized<CanvasSummary> & { body: CanvasBody; bodyEncrypted: null })[] => [
  {
    id: CANVAS,
    userId: USER.id,
    scheme: 'server-key',
    resharingPolicy: 'owner-only',
    isPublic: false,
    publicToken: null,
    publicRole: null,
    name: 'Saturday plans',
    description: 'Coffee, a ride, and the museum',
    icon: 'Map',
    iconColor: 'violet',
    metadataEncrypted: null,
    metadataKeyVersion: 1,
    futureCrdtFormatVersion: null,
    archivedAt: null,
    createdAt: daysAgo(12),
    updatedAt: daysAgo(1),
    body: canvasBody,
    bodyEncrypted: null,
  },
]

function savedTrip(id: string, name: string, mode: string, recordedMode = mode): Serialized<SavedTrip> {
  const trip = recordedTrips(recordedMode).trips[0]
  const keys = { ...sealed, tripId: id }
  return {
    id,
    userId: USER.id,
    metadataEncrypted: encryptTripMetadata({ ...keys, metadata: { name } }),
    metadataKeyVersion: 1,
    bodyEncrypted: encryptTripBody({
      ...keys,
      body: {
        request: { wp: [`${HOME.lat},${HOME.lng},Home`, `${discovery.geometry.value.center.lat},${discovery.geometry.value.center.lng},Discovery Place Science`], mode },
        trip,
      },
    }),
    archivedAt: null,
    createdAt: daysAgo(6),
    updatedAt: daysAgo(6),
  }
}

export const trips = () => [
  savedTrip('7a000000-0000-4000-8000-000000000001', 'Blue Line to the museum', 'transit'),
  savedTrip('7a000000-0000-4000-8000-000000000002', 'Drive uptown', 'driving'),
  savedTrip('7a000000-0000-4000-8000-000000000003', 'Walk to the museum', 'walking'),
  savedTrip('7a000000-0000-4000-8000-000000000004', 'Ride to the museum', 'cycling', 'biking'),
]

const recentPlace = (place: Place, minutes: number): RecentPlaceEntry => ({
  id: place.id,
  title: place.name.value ?? '',
  subtitle: place.placeType.value,
  icon: place.icon?.icon,
  iconPack: place.icon?.iconPack,
  category: place.icon?.category as RecentPlaceEntry['category'],
  lat: place.geometry.value.center.lat,
  lng: place.geometry.value.center.lng,
  at: Date.parse(minutesAgo(minutes)),
})

/** Oldest first, as the blob stores them. */
export const recentPlaces = () => ({
  version: 1,
  entries: [recentPlace(optimist, 3000), ...searchPlaces('coffee').slice(0, 2).map((p, i) => recentPlace(p, 1500 - i * 100)), recentPlace(amelies, 600), recentPlace(discovery, 45)],
})

export const recentSearches = () => ({
  version: 1,
  entries: [
    { query: 'tacos', at: Date.parse(daysAgo(4)), kind: 'text' },
    { query: 'Museum', at: Date.parse(daysAgo(2)), kind: 'category', categoryId: 'tourism/museum', iconName: 'museum', iconPack: 'maki', iconCategory: 'entertainment' },
    { query: 'coffee', at: Date.parse(minutesAgo(90)), kind: 'text' },
  ] satisfies RecentSearchEntry[],
})
