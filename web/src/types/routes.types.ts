/**
 * Custom user-built routes (client types).
 *
 * Mirrors collections: `scheme` governs body storage; metadata is always
 * E2EE. Decrypted display fields (name/description/icon/iconColor) and the
 * decrypted `body` are populated client-side after fetch and NEVER sent
 * back to the server in cleartext for user-e2ee routes.
 */

import type { EncryptionScheme } from '@/types/library.types'
import type { IconPack } from '@/types/icon.types'
import type { Route as RouteRow, RouteBody, RouteMode } from '@server/schema/routes.schema'
import type { ClientRow } from '@/types/row.types'

export type {
  RouteBody,
  RouteCue,
  RouteEdge,
  RouteMode,
  RoutePathMode,
  RouteBicycleType,
  RoutePreferences,
  RouteSegment,
  RouteStats,
  RouteWaypoint,
} from '@server/schema/routes.schema'

export type RouteScheme = EncryptionScheme

/** A route row, plus the display fields the client decrypts from `metadataEncrypted`. */
export type Route = ClientRow<RouteRow, 'metadataKeyVersion' | 'resharingPolicy'> & {
  name?: string
  description?: string
  icon?: string
  iconPack?: IconPack
  iconColor?: string
}

export interface CreateRouteParams {
  name: string
  description?: string
  icon?: string
  iconColor?: string
  mode: RouteMode
  scheme?: RouteScheme
  isPublic?: boolean
  body: RouteBody
}
