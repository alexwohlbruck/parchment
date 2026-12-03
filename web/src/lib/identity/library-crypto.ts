/**
 * Library record encryption: collections, canvases, routes and saved trips.
 *
 * Each collection / canvas has its own AES key, derived deterministically
 * from the user's seed + entity id via HKDF. Metadata (name, description,
 * icon, color, …) rides in a v2 envelope. AAD binds user + entity so
 * metadata cross-swap fails AEAD.
 *
 * Deferred (tracked as follow-up):
 * - Multi-user canvas collaboration: ECIES-seal the canvas key to each
 *   collaborator's long-term X25519 pub. Revocation = rotate key + reseal.
 * - Dropping legacy cleartext columns on `collections` once all read-paths
 *   use the encrypted envelope.
 * - Yjs CRDT document-level encryption when collab lands
 *   (see library.schema.ts `futureCrdtFormatVersion` field).
 */

import {
  encryptEnvelopeString,
  decryptEnvelopeString,
  type AAD,
} from './crypto-envelope'
import { deriveCollectionKey } from './federation-crypto'
import type { DecryptedPoint } from '@/types/library.types'
import type { IconPack } from '@/types/icon.types'

const COLLECTION_CONTEXT = 'parchment-collection-metadata-v1'
const CANVAS_CONTEXT = 'parchment-canvas-metadata-v1'
const CANVAS_BODY_CONTEXT = 'parchment-canvas-body-v1'
const ROUTE_METADATA_CONTEXT = 'parchment-route-metadata-v1'
const ROUTE_BODY_CONTEXT = 'parchment-route-body-v1'
const TRIP_METADATA_CONTEXT = 'parchment-trip-metadata-v1'
const TRIP_BODY_CONTEXT = 'parchment-trip-body-v1'

export interface CollectionMetadata {
  name?: string
  description?: string
  icon?: string
  /**
   * Which icon pack `icon` is drawn from. Defaults to lucide when absent
   * so existing collections (which never carried this field) keep
   * rendering correctly.
   */
  iconPack?: IconPack
  iconColor?: string
  isPublic?: boolean
}

export interface CanvasMetadata {
  name?: string
  description?: string
  icon?: string
  iconPack?: IconPack
  iconColor?: string
  // Canvas rendering hints / style tokens live here; shape is intentionally
  // loose so future canvas features can extend without a schema migration.
  style?: Record<string, unknown>
}

function collectionAAD(params: {
  userId: string
  collectionId: string
}): AAD {
  return {
    userId: params.userId,
    recordType: 'collection-metadata',
    recordId: params.collectionId,
    keyContext: COLLECTION_CONTEXT,
  }
}

/**
 * Where a collection key comes from: the owner derives it from their seed, a
 * share recipient holds it outright for the collection's current version.
 */
export type CollectionKeySource = { seed: Uint8Array } | { key: Uint8Array }

function collectionKeyFrom(
  source: CollectionKeySource,
  collectionId: string,
  version: number,
): Uint8Array {
  return 'key' in source
    ? source.key
    : deriveCollectionKey(source.seed, collectionId, version)
}

export function encryptCollectionMetadata(params: {
  metadata: CollectionMetadata
  source: CollectionKeySource
  userId: string
  collectionId: string
  keyVersion?: number
}): string {
  const key = collectionKeyFrom(
    params.source,
    params.collectionId,
    params.keyVersion ?? 1,
  )
  return encryptEnvelopeString({
    plaintext: JSON.stringify(params.metadata),
    key,
    aad: collectionAAD({
      userId: params.userId,
      collectionId: params.collectionId,
    }),
  })
}

/**
 * Older envelopes were sealed under the v1 key regardless of rotation, or
 * with the points' AAD context by the scheme switch; both still open.
 */
export function decryptCollectionMetadata(params: {
  envelope: string
  source: CollectionKeySource
  userId: string
  collectionId: string
  keyVersion?: number
}): CollectionMetadata {
  const version = params.keyVersion ?? 1
  const attempts: Array<{ version: number; aad: AAD }> = [
    { version, aad: collectionAAD(params) },
    {
      version,
      aad: {
        ...collectionAAD(params),
        keyContext: `parchment-collection-${params.collectionId}`,
      },
    },
    // Only the owner can re-derive an older version's key.
    ...('seed' in params.source ? [{ version: 1, aad: collectionAAD(params) }] : []),
  ]

  let lastError: unknown
  for (const attempt of attempts) {
    try {
      const plaintext = decryptEnvelopeString({
        envelope: params.envelope,
        key: collectionKeyFrom(params.source, params.collectionId, attempt.version),
        aad: attempt.aad,
      })
      return JSON.parse(plaintext) as CollectionMetadata
    } catch (err) {
      lastError = err
    }
  }
  throw lastError
}

/** The display metadata a hydrated collection carries. */
export function collectionMetadataOf(collection: {
  name?: string | null
  description?: string | null
  icon?: string | null
  iconPack?: IconPack | null
  iconColor?: string | null
}): CollectionMetadata {
  return {
    name: collection.name ?? undefined,
    description: collection.description ?? undefined,
    icon: collection.icon ?? undefined,
    iconPack: collection.iconPack ?? undefined,
    iconColor: collection.iconColor ?? undefined,
  }
}

/**
 * AAD for a point inside a `user-e2ee` collection.
 *
 * Note the key context is per-collection (`parchment-collection-<id>`), not
 * the metadata context above — points and metadata are bound separately so a
 * metadata envelope can't be replayed as a point or vice versa.
 */
export function collectionPointAAD(params: {
  collectionId: string
  pointId: string
  ownerUserId: string
}): AAD {
  return {
    userId: params.ownerUserId,
    recordType: 'encrypted-point',
    recordId: params.pointId,
    keyContext: `parchment-collection-${params.collectionId}`,
  }
}

/** The place a point holds, before it has an id. */
export type CollectionPointFields = Omit<DecryptedPoint, 'id'>

/**
 * Seal a place as a point. `pointId` is minted by the caller: the AAD binds
 * it, so it has to exist before the server sees the row.
 */
export function encryptCollectionPoint(params: {
  point: CollectionPointFields
  pointId: string
  source: CollectionKeySource
  ownerUserId: string
  collectionId: string
  keyVersion?: number
}): string {
  const { point } = params
  return encryptEnvelopeString({
    plaintext: JSON.stringify({
      externalIds: point.externalIds,
      name: point.name,
      address: point.address ?? null,
      lat: point.lat,
      lng: point.lng,
      icon: point.icon,
      iconPack: point.iconPack,
      iconColor: point.iconColor,
      frequentType: point.frequentType ?? null,
    }),
    key: collectionKeyFrom(params.source, params.collectionId, params.keyVersion ?? 1),
    aad: collectionPointAAD({
      collectionId: params.collectionId,
      pointId: params.pointId,
      ownerUserId: params.ownerUserId,
    }),
  })
}

/**
 * Decrypt one stored point into the plaintext place it represents.
 *
 * `keyVersion` must be the collection's CURRENT `metadataKeyVersion` — points
 * are re-encrypted under the new key whenever the collection rotates or
 * switches scheme, so an older version silently fails AEAD.
 */
export function decryptCollectionPoint(params: {
  point: { id: string; encryptedData: string }
  source: CollectionKeySource
  ownerUserId: string
  collectionId: string
  keyVersion?: number
}): DecryptedPoint {
  const key = collectionKeyFrom(
    params.source,
    params.collectionId,
    params.keyVersion ?? 1,
  )
  const plaintext = decryptEnvelopeString({
    envelope: params.point.encryptedData,
    key,
    aad: collectionPointAAD({
      collectionId: params.collectionId,
      pointId: params.point.id,
      ownerUserId: params.ownerUserId,
    }),
  })
  const parsed = JSON.parse(plaintext) as Partial<DecryptedPoint>

  return {
    id: params.point.id,
    externalIds: parsed.externalIds ?? {},
    name: parsed.name ?? '',
    address: parsed.address ?? null,
    lat: parsed.lat as number,
    lng: parsed.lng as number,
    icon: parsed.icon ?? 'map-pin',
    // Absent on every point written before icon packs existed.
    iconPack: parsed.iconPack ?? 'lucide',
    iconColor: parsed.iconColor ?? '#F43F5E',
    frequentType: parsed.frequentType ?? null,
  }
}

/**
 * One kind of per-record envelope. Each kind gets its own key derivation
 * (HKDF(seed, `${keyPrefix}:${id}`)) and AAD, so one kind's key can never
 * open another's — belt + suspenders on top of the AAD binding.
 */
interface SealedKind {
  keyPrefix: string
  recordType: string
  keyContext: string
}

interface SealParams {
  seed: Uint8Array
  userId: string
  id: string
}

function sealRecord(kind: SealedKind, value: unknown, params: SealParams): string {
  return encryptEnvelopeString({
    plaintext: JSON.stringify(value),
    key: deriveCollectionKey(params.seed, `${kind.keyPrefix}:${params.id}`),
    aad: {
      userId: params.userId,
      recordType: kind.recordType,
      recordId: params.id,
      keyContext: kind.keyContext,
    },
  })
}

function openRecord<T>(kind: SealedKind, envelope: string, params: SealParams): T {
  const plaintext = decryptEnvelopeString({
    envelope,
    key: deriveCollectionKey(params.seed, `${kind.keyPrefix}:${params.id}`),
    aad: {
      userId: params.userId,
      recordType: kind.recordType,
      recordId: params.id,
      keyContext: kind.keyContext,
    },
  })
  return JSON.parse(plaintext) as T
}

const CANVAS_METADATA: SealedKind = {
  keyPrefix: 'canvas',
  recordType: 'canvas-metadata',
  keyContext: CANVAS_CONTEXT,
}
// A canvas body is its layer stack: style layers, references to library
// layers, and collection ids.
const CANVAS_BODY: SealedKind = {
  keyPrefix: 'canvas-body',
  recordType: 'canvas-body',
  keyContext: CANVAS_BODY_CONTEXT,
}

export function encryptCanvasMetadata(params: {
  metadata: CanvasMetadata
  seed: Uint8Array
  userId: string
  canvasId: string
}): string {
  return sealRecord(CANVAS_METADATA, params.metadata, { ...params, id: params.canvasId })
}

export function decryptCanvasMetadata(params: {
  envelope: string
  seed: Uint8Array
  userId: string
  canvasId: string
}): CanvasMetadata {
  return openRecord(CANVAS_METADATA, params.envelope, { ...params, id: params.canvasId })
}

/** Encrypt a canvas body (user-e2ee canvases only). */
export function encryptCanvasBody(params: {
  body: unknown
  seed: Uint8Array
  userId: string
  canvasId: string
}): string {
  return sealRecord(CANVAS_BODY, params.body, { ...params, id: params.canvasId })
}

export function decryptCanvasBody<T = unknown>(params: {
  envelope: string
  seed: Uint8Array
  userId: string
  canvasId: string
}): T {
  return openRecord<T>(CANVAS_BODY, params.envelope, { ...params, id: params.canvasId })
}

// ── Custom routes ─────────────────────────────────────────────────────────
//
// Display metadata is ALWAYS encrypted; the body (waypoints + geometry +
// stats) is cleartext for server-key routes and encrypted for user-e2ee ones.

export interface RouteMetadata {
  name?: string
  description?: string
  icon?: string
  iconPack?: IconPack
  iconColor?: string
}

const ROUTE_METADATA: SealedKind = {
  keyPrefix: 'route',
  recordType: 'route-metadata',
  keyContext: ROUTE_METADATA_CONTEXT,
}
const ROUTE_BODY: SealedKind = {
  keyPrefix: 'route-body',
  recordType: 'route-body',
  keyContext: ROUTE_BODY_CONTEXT,
}

export function encryptRouteMetadata(params: {
  metadata: RouteMetadata
  seed: Uint8Array
  userId: string
  routeId: string
}): string {
  return sealRecord(ROUTE_METADATA, params.metadata, { ...params, id: params.routeId })
}

export function decryptRouteMetadata(params: {
  envelope: string
  seed: Uint8Array
  userId: string
  routeId: string
}): RouteMetadata {
  return openRecord(ROUTE_METADATA, params.envelope, { ...params, id: params.routeId })
}

/** Encrypt a route body (user-e2ee routes only). Returns the envelope string. */
export function encryptRouteBody(params: {
  body: unknown
  seed: Uint8Array
  userId: string
  routeId: string
}): string {
  return sealRecord(ROUTE_BODY, params.body, { ...params, id: params.routeId })
}

export function decryptRouteBody<T = unknown>(params: {
  envelope: string
  seed: Uint8Array
  userId: string
  routeId: string
}): T {
  return openRecord<T>(ROUTE_BODY, params.envelope, { ...params, id: params.routeId })
}

// ── Saved trips ───────────────────────────────────────────────────────────
//
// Always end-to-end encrypted: both the name and the trip itself.

export interface TripMetadata {
  name?: string
}

const TRIP_METADATA: SealedKind = {
  keyPrefix: 'trip',
  recordType: 'trip-metadata',
  keyContext: TRIP_METADATA_CONTEXT,
}
const TRIP_BODY: SealedKind = {
  keyPrefix: 'trip-body',
  recordType: 'trip-body',
  keyContext: TRIP_BODY_CONTEXT,
}

export function encryptTripMetadata(params: {
  metadata: TripMetadata
  seed: Uint8Array
  userId: string
  tripId: string
}): string {
  return sealRecord(TRIP_METADATA, params.metadata, { ...params, id: params.tripId })
}

export function decryptTripMetadata(params: {
  envelope: string
  seed: Uint8Array
  userId: string
  tripId: string
}): TripMetadata {
  return openRecord(TRIP_METADATA, params.envelope, { ...params, id: params.tripId })
}

export function encryptTripBody(params: {
  body: unknown
  seed: Uint8Array
  userId: string
  tripId: string
}): string {
  return sealRecord(TRIP_BODY, params.body, { ...params, id: params.tripId })
}

export function decryptTripBody<T = unknown>(params: {
  envelope: string
  seed: Uint8Array
  userId: string
  tripId: string
}): T {
  return openRecord<T>(TRIP_BODY, params.envelope, { ...params, id: params.tripId })
}
