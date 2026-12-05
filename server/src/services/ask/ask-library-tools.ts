import {
  createBookmark,
  findBookmarkByExternalIds,
  getBookmarks,
  searchBookmarks,
  updateBookmark,
} from '../library/bookmarks.service'
import {
  getBookmarksInCollection,
  getCollections,
  getSharedCollections,
} from '../library/collections.service'
import type { Bookmark } from '../../types/library.types'
import { getUserVehicles } from '../user/vehicle.service'
import { hasPermission } from '../auth/auth.service'
import { getPermissions } from '../auth/permissions.service'
import { PermissionId } from '../../types/auth.types'
import { distanceText } from '../../lib/ask/distance-text'
import { distance } from '@turf/turf'
import { AskToolError, endpoint, pointSchema, type AskContext, type AskTool, type PointArg } from './ask-tool-base'

const PAGE = 100

/** One page of `items`, and where the next one starts if there is more. */
function page<T>(items: T[], offset = 0) {
  const start = Math.max(0, Math.floor(offset))
  const next = start + PAGE
  return {
    total: items.length,
    items: items.slice(start, next),
    ...(next < items.length && { next_offset: next }),
  }
}

function placeSummary(
  bookmark: Pick<Bookmark, 'name' | 'address' | 'frequentType' | 'lat' | 'lng'>,
  context: AskContext,
) {
  const origin = context.places.get('here') ?? context.origin
  return {
    name: bookmark.name,
    ...(bookmark.address && { address: bookmark.address }),
    ...(bookmark.frequentType && { kind: bookmark.frequentType }),
    lat: bookmark.lat,
    lng: bookmark.lng,
    ...(origin && {
      distance: distanceText(
        distance([origin.lng, origin.lat], [bookmark.lng, bookmark.lat], { units: 'meters' }),
        context.units,
      ),
    }),
  }
}

const savedPlaces: AskTool<{ query?: string; offset?: number }> = {
  name: 'saved_places',
  description: `Every place the user has saved, with the ids of the collections each is in (as my_collections lists them) and coordinates to plan trips or search near. Filter by name or address with query. Pages of ${PAGE}: pass next_offset for more. Places in private collections are end-to-end encrypted and not included.`,
  parameters: {
    type: 'object',
    properties: {
      query: { type: 'string' },
      offset: { type: 'number', description: 'next_offset from the previous page' },
    },
  },
  label: () => 'Checking your saved places',
  detail: ({ query }) => query,
  async run({ query, offset }, context) {
    const [bookmarks, collections] = await Promise.all([
      getBookmarks(context.userId),
      readableCollections(context.userId),
    ])
    const matches = query?.trim()
      ? new Set((await searchBookmarks(context.userId, query.trim())).map(({ id }) => id))
      : undefined
    const readable = new Set(collections.map(({ id }) => id))
    const { items, ...rest } = page(
      matches ? bookmarks.filter(({ id }) => matches.has(id)) : bookmarks,
      offset,
    )
    return {
      ...rest,
      places: items.map((bookmark) => {
        const collectionIds = bookmark.collectionIds.filter((id) => readable.has(id))
        return {
          ...placeSummary(bookmark, context),
          ...(collectionIds.length && { collection_ids: collectionIds }),
        }
      }),
    }
  },
}

const myVehicles: AskTool<Record<string, never>> = {
  name: 'my_vehicles',
  description:
    'The user\'s own cars, bikes and scooters, and where each was last parked. For "where\'s my car".',
  parameters: { type: 'object', properties: {} },
  label: () => 'Checking your vehicles',
  async run(_args, context) {
    const vehicles = await getUserVehicles(context.userId)
    return vehicles.map((vehicle) => ({
      name: vehicle.name ?? vehicle.type,
      type: vehicle.type,
      in_use: vehicle.isActive,
      ...(vehicle.lastKnownLat != null &&
        vehicle.lastKnownLng != null && {
          parked_at: { lat: vehicle.lastKnownLat, lng: vehicle.lastKnownLng },
          parked_since: vehicle.locationUpdatedAt?.toISOString(),
        }),
    }))
  },
}

export async function requireLibrary(userId: string) {
  if (!hasPermission(await getPermissions(userId), PermissionId.LIBRARY_WRITE)) {
    throw new AskToolError('Saving to the library needs a Basic or Premium plan.')
  }
}

const SAMPLE = 3

/** The user's own collections a plaintext bookmark may join: private ones keep their places encrypted. */
async function writableCollections(userId: string) {
  const collections = await getCollections(userId)
  return collections
    .filter((collection) => collection.scheme !== 'user-e2ee' && !collection.archivedAt)
    .map((collection) => ({ id: collection.id, name: collection.name }))
}

/** Every collection whose places the server can read: the user's own and those shared with them, archived or not. */
async function readableCollections(userId: string) {
  const [owned, shared] = await Promise.all([getCollections(userId), getSharedCollections(userId)])
  return [
    ...owned.map((collection) => ({ ...collection, sharedBy: undefined })),
    ...shared.map((collection) => ({ ...collection, sharedBy: collection.senderHandle })),
  ]
    .filter((collection) => collection.scheme !== 'user-e2ee')
    .map((collection) => ({
      id: collection.id,
      name: collection.name,
      ownerId: collection.userId,
      archived: !!collection.archivedAt,
      sharedBy: collection.sharedBy,
    }))
}

const myCollections: AskTool<Record<string, never>> = {
  name: 'my_collections',
  description:
    "Every collection of saved places the user can read: their own, archived ones, and ones friends shared with them, with how many places each holds and a few of them. collection_places lists all of a collection's places. Some names are encrypted: tell those apart by their places. Private collections are end-to-end encrypted, so Parchment cannot read or list them.",
  parameters: { type: 'object', properties: {} },
  label: () => 'Checking your collections',
  async run(_args, context) {
    const [collections, writable] = await Promise.all([
      readableCollections(context.userId),
      writableCollections(context.userId),
    ])
    const canSave = new Set(writable.map(({ id }) => id))
    return Promise.all(
      collections.map(async ({ id, name, ownerId, archived, sharedBy }) => {
        const places = await getBookmarksInCollection(id, ownerId)
        return {
          id,
          ...(name ? { name } : { name_hidden: true }),
          places: places.length,
          ...(places.length && { for_example: places.slice(0, SAMPLE).map((place) => place.name) }),
          ...(archived && { archived }),
          ...(sharedBy && { shared_by: sharedBy }),
          ...(!canSave.has(id) && { save_place: false }),
        }
      }),
    )
  },
}

const collectionPlaces: AskTool<{ collection_id: string; offset?: number }> = {
  name: 'collection_places',
  description: `Every place in one of the user's collections, with addresses and coordinates. Pages of ${PAGE}: pass next_offset for more.`,
  parameters: {
    type: 'object',
    properties: {
      collection_id: { type: 'string', description: 'From my_collections' },
      offset: { type: 'number', description: 'next_offset from the previous page' },
    },
    required: ['collection_id'],
  },
  label: () => 'Opening your collection',
  async run({ collection_id, offset }, context) {
    const collection = (await readableCollections(context.userId)).find(({ id }) => id === collection_id)
    if (!collection) {
      throw new AskToolError(`Unknown collection ${collection_id}. Use an id my_collections returned.`)
    }
    const { items, ...rest } = page(await getBookmarksInCollection(collection.id, collection.ownerId), offset)
    return {
      ...(collection.name && { collection: collection.name }),
      ...rest,
      places: items.map((bookmark) => placeSummary(bookmark as Bookmark, context)),
    }
  },
}

const savePlace: AskTool<{ place: PointArg; collection_id?: string; name?: string }> = {
  name: 'save_place',
  description:
    "Save a place to one of the user's collections, only when they ask to save, bookmark or add it. Without collection_id it goes to their first collection.",
  parameters: {
    type: 'object',
    properties: {
      place: pointSchema('The place to save: a place id a tool returned.'),
      collection_id: { type: 'string', description: 'From my_collections' },
      name: { type: 'string', description: "Only to rename it, e.g. \"Mom's\"" },
    },
    required: ['place'],
  },
  label: () => 'Saving the place',
  async run(args, context) {
    await requireLibrary(context.userId)
    const point = await endpoint(args.place, context)
    const place = point.placeId ? context.seen.get(point.placeId) : undefined
    if (!place?.externalIds || !Object.keys(place.externalIds).length) {
      throw new AskToolError('Only a place a tool returned can be saved: find it first and pass its id.')
    }
    const collections = await writableCollections(context.userId)
    const collection = args.collection_id
      ? collections.find(({ id }) => id === args.collection_id)
      : collections[0]
    if (!collection) {
      throw new AskToolError(
        args.collection_id ? `Unknown collection ${args.collection_id}. Use an id my_collections returned.` : 'No collection to save into.',
      )
    }
    const name = args.name?.trim() || point.name || 'Place'
    const existing = await findBookmarkByExternalIds(place.externalIds, context.userId)
    if (existing) {
      if (!existing.collectionIds.includes(collection.id)) {
        await updateBookmark(existing.bookmark.id, context.userId, {
          collectionIds: [...existing.collectionIds, collection.id],
        })
      }
    } else {
      await createBookmark(
        {
          userId: context.userId,
          externalIds: place.externalIds,
          name,
          address: place.address?.value?.formatted,
          lat: point.lat,
          lng: point.lng,
          ...(place.icon && { icon: place.icon.icon, iconPack: place.icon.iconPack }),
        },
        [collection.id],
      )
    }
    return { saved: true, name, ...(collection.name && { collection: collection.name }) }
  },
}

export const libraryTools: AskTool[] = [savedPlaces, myVehicles, myCollections, collectionPlaces, savePlace]
