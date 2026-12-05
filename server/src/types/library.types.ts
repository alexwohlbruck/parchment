import type { ShareRole } from '../schema/shares.schema'
import {
  bookmarks,
  collections,
  bookmarksCollections,
  type CollectionScheme,
} from '../schema/library.schema'

// For API responses, we want to expose lat/lng instead of raw geometry
export type Bookmark = Omit<typeof bookmarks.$inferSelect, 'geometry'> & {
  lat: number
  lng: number
}

export type BookmarkWithCollections = Bookmark & { collectionIds: string[] }

/** A collection as its public link shows it: no owner, token or encrypted metadata. */
export type PublicCollection = Pick<
  Collection,
  'id' | 'scheme' | 'name' | 'description' | 'icon' | 'iconPack' | 'iconColor' | 'publicRole' | 'createdAt' | 'updatedAt'
>

/** A place in a public collection: no owner, and no home or work label. */
export type PublicBookmark = Pick<
  Bookmark,
  'id' | 'externalIds' | 'name' | 'address' | 'lat' | 'lng' | 'icon' | 'iconPack' | 'iconColor' | 'createdAt' | 'updatedAt'
>

export interface PublicCollectionView {
  collection: PublicCollection
  bookmarks: PublicBookmark[]
}
export type Collection = typeof collections.$inferSelect
export type NewCollection = typeof collections.$inferInsert
/** A collection as one user sees it: with when they archived it, if they did. */
export type CollectionForUser = Collection & { archivedAt: Date | null }
export type BookmarkCollection = typeof bookmarksCollections.$inferSelect
export type NewBookmarkCollection = typeof bookmarksCollections.$inferInsert

export type CreateBookmarkParams = {
  externalIds: Record<string, string> // Must include at least 'osm' key
  name: string
  address?: string
  lat: number
  lng: number
  icon?: string
  iconPack?: 'lucide' | 'maki'
  iconColor?: string
  frequentType?: 'home' | 'work' | 'school' | 'custom'
  userId: string
}

export type CollectionMetadata = Pick<
  NewCollection,
  'name' | 'description' | 'icon' | 'iconPack' | 'iconColor'
>

export type CollectionUpdate = CollectionMetadata & {
  metadataEncrypted?: string
  isPublic?: boolean
}

export type CreateCollectionParams = CollectionMetadata & {
  scheme?: CollectionScheme
  metadataEncrypted?: string
  metadataKeyVersion?: number
  isPublic?: boolean
  userId: string
}

/**
 * Fields the recipient needs to decrypt a shared collection's metadata.
 * For shared rows, the owner encrypted the display metadata (name, icon,
 * etc.) into the ECIES friend-share envelope alongside the collection
 * identifier. The client uses `senderHandle` to look up the sender's
 * long-term X25519 pubkey (from its friends store) and then decrypts
 * `{encryptedData, nonce}`.
 *
 * Absent on owner rows — owners already have their own K_m to decrypt
 * the authoritative `metadataEncrypted` envelope.
 */
export interface ShareEnvelopeAttachment {
  shareEnvelope: {
    encryptedData: string
    nonce: string
  }
  senderHandle: string
}

export type CollectionWithAccess = CollectionForUser & {
  role: 'owner' | ShareRole
} & Partial<ShareEnvelopeAttachment>

export type SharedCollection = CollectionForUser & {
  role: ShareRole
} & ShareEnvelopeAttachment

export interface PublicLink {
  publicToken: string
  publicRole: 'viewer'
}
