import { DEFAULT_GROUP_TEMPLATES, DEFAULT_LAYER_TEMPLATES, resolveProxyUrls } from '../../../server/src/constants/default-layers'
import { get, type Route } from '../router'
import { sealBlob } from '../identity'
import { askThreads } from '../fixtures/ask'
import {
  bookmarks,
  canvases,
  collections,
  collectionWithBookmarks,
  encryptedPoints,
  privateCollections,
  sharedCollections,
  frequents,
  recentPlaces,
  recentSearches,
  routes as savedRoutes,
  trips,
} from '../fixtures/library'

const notFound = () => Response.json({ message: 'Not found' }, { status: 404 })
const byId = <T extends { id: string }>(items: T[], id: string) => items.find((item) => item.id === id) ?? notFound()

const BLOBS: Record<string, () => unknown> = {
  'recent-places': recentPlaces,
  'search-history': recentSearches,
  'ask-threads': askThreads,
}

export const routes: Route[] = [
  get('/library/collections', () => [...collections, ...privateCollections]),
  get('/library/collections/shared-with-me', sharedCollections),
  get('/library/collections/:id', ({ params }) => collectionWithBookmarks(params.id) ?? notFound()),
  get('/library/collections/:id/encrypted-points', ({ params }) => ({ points: encryptedPoints(params.id) })),
  get('/library/bookmarks', () => bookmarks),
  get('/library/bookmarks/frequents', frequents),
  get('/library/bookmarks/:id/collections', ({ params }) =>
    collections.filter((c) => bookmarks.find((b) => b.id === params.id)?.collectionIds.includes(c.id)),
  ),
  get('/library/routes', savedRoutes),
  get('/library/routes/:id', ({ params }) => byId(savedRoutes(), params.id)),
  get('/library/trips', trips),
  get('/library/trips/:id', ({ params }) => byId(trips(), params.id)),
  get('/library/canvases', canvases),
  get('/library/canvases/:id', ({ params }) => byId(canvases(), params.id)),
  get('/library/layers', () => []),
  get('/library/layers/groups', () => []),
  get('/library/layers/default-state', () => []),
  get('/library/layers/defaults', ({ origin }) => ({
    layers: DEFAULT_LAYER_TEMPLATES.map((template) => ({
      ...template,
      configuration: resolveProxyUrls(template.configuration, origin),
    })),
    groups: DEFAULT_GROUP_TEMPLATES,
  })),

  get('/users/me/blobs', () => ({ blobs: Object.keys(BLOBS).map((blobType) => ({ blobType, kmVersion: 1 })) })),
  get('/users/me/blobs/:type', ({ params }) => {
    const value = BLOBS[params.type]
    return value ? sealBlob(params.type, value()) : null
  }),
]
