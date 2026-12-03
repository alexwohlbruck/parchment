import type { IconPack } from '@/types/icon.types'
import type { CollectionScheme, ResharingPolicy } from '@server/schema/library.schema'
import type { ShareRole } from '@server/schema/shares.schema'
import type { Collection as CollectionRow } from '@server/types/library.types'
import type { Serialized } from '@server/types/wire.types'

export type { CollectionScheme, ResharingPolicy, ShareRole }
/** Whether a record is readable by the server or end-to-end encrypted. */
export type EncryptionScheme = CollectionScheme

export interface Bookmark {
  id: string
  externalIds: Record<string, string>
  name: string
  address?: string
  lat: number
  lng: number
  /**
   * The bookmarked POI's own icon/colour, stamped by the server at creation.
   * Not user-editable — there is no picker and the update endpoint rejects
   * them. Collection lists render from these; the map uses the parent
   * collection's look instead, and frequents use their type's fixed look.
   */
  icon: string
  iconPack?: IconPack
  iconColor: string
  frequentType?: 'home' | 'work' | 'school' | 'custom'
  userId: string
  createdAt: string
  updatedAt: string
  /**
   * Collections this bookmark belongs to, most recently added FIRST — the map
   * styles a bookmark after `collectionIds[0]`, so the order matters.
   *
   * Only populated by the list-all fetch (`GET /library/bookmarks`);
   * single-bookmark responses omit it, so treat absent as "membership
   * unknown", not "belongs to nothing".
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
