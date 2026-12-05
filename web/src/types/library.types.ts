import type { IconPack } from '@/types/icon.types'
import type { CollectionScheme, ResharingPolicy } from '@server/schema/library.schema'
import type { ShareRole } from '@server/schema/shares.schema'
import type {
  Bookmark as ServerBookmark,
  Collection as CollectionRow,
  PublicCollectionView as ServerPublicCollectionView,
} from '@server/types/library.types'
import type { Serialized } from '@server/types/wire.types'
import type { ClientRow } from '@/types/row.types'

export type { CollectionScheme, ResharingPolicy, ShareRole }
/** Whether a record is readable by the server or end-to-end encrypted. */
export type EncryptionScheme = CollectionScheme

/**
 * `icon`, `iconPack` and `iconColor` describe the bookmarked place and are
 * stamped by the server at creation; the update endpoint rejects them.
 */
export type Bookmark = ClientRow<ServerBookmark, 'iconPack'> & {
  /**
   * Most recently added first: the map styles a bookmark after `collectionIds[0]`.
   * Only list-all and create/update responses carry it; absent means unknown.
   */
  collectionIds?: string[]
}

/**
 * A point from a `user-e2ee` collection after client-side decryption.
 *
 * Mirrors the plaintext payload written by the scheme-switch upgrade in
 * `collection-scheme-switch.ts` — which predates `iconPack`, so that field is
 * absent on every existing point and callers must default it.
 */
export interface DecryptedPoint {
  id: string
  externalIds: Record<string, string>
  name: string
  address?: string | null
  lat: number
  lng: number
  icon: string
  iconPack?: IconPack
  iconColor: string
  frequentType?: string | null
  createdAt?: string
  updatedAt?: string
}

export type PublicCollectionView = Serialized<ServerPublicCollectionView>
export type PublicCollection = PublicCollectionView['collection']
export type PublicBookmark = PublicCollectionView['bookmarks'][number]

export type Collection = Serialized<CollectionRow> & {
  // Client-only: the metadata is encrypted and this device can't open it.
  locked?: boolean

  // When the caller archived it. Per user: a share recipient's archive is
  // their own. Only list and `/:id` fetches carry it.
  archivedAt?: string | null

  // Caller's effective role on this collection. `'owner'` on collections the
  // caller owns; a `ShareRole` when the collection is shared TO the caller.
  role?: 'owner' | ShareRole

  // On a collection shared TO the caller: the ECIES envelope the sender
  // encrypted for them, and the sender's federated handle.
  shareEnvelope?: {
    encryptedData: string
    nonce: string
  }
  senderHandle?: string
}

export interface CreateBookmarkParams {
  externalIds: Record<string, string>
  name: string
  address?: string
  lat: number
  lng: number
  icon?: string
  iconPack?: IconPack
  iconColor?: string
  frequentType?: 'home' | 'work' | 'school' | 'custom'
}

export interface CreateCollectionParams {
  scheme?: CollectionScheme
  name: string
  description?: string
  icon?: string
  iconPack?: IconPack
  iconColor?: string
  isPublic?: boolean
}
