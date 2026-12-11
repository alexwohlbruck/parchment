import type { Place, PlaceCategory } from '@/types/place.types'
import type { RouteBulletStyle } from '@/types/transit.types'
import type { IconPack } from '@/types/icon.types'
import { formatAddress } from '@/lib/place/place-details'

/** A committed search — a free-text query, a POI category, or a brand. */
export interface RecentSearchEntry {
  /** Display text: the typed query, the category's human name, or the brand name. */
  query: string
  at: number // epoch ms
  /** 'text' (default), 'category', 'brand' or 'ask'. A category/brand recent re-runs that browse; an ask reopens its conversation. */
  kind?: 'text' | 'category' | 'brand' | 'ask'
  /** Present when kind === 'ask' — the saved conversation the question started. */
  threadId?: string
  /** Present when kind === 'category' — the category id to re-run (e.g. "amenity/bicycle_parking"). */
  categoryId?: string
  /** Present when kind === 'brand' — the brand key to re-run (QID or "name:<lower>"). */
  brandKey?: string
  /** Present when kind === 'brand' — the original-cased brand name for the browse filter. */
  brandName?: string
  /** Present when kind === 'brand' — the brand logo URL, for the recents chip. */
  brandLogoUrl?: string
  /** Category icon glyph, stored so the empty-state palette can render it without loading the category store. */
  iconName?: string
  iconPack?: IconPack
  /** Category class, drives the display colour via getCategoryColor. */
  iconCategory?: string
}

/**
 * A recently-viewed place. Compact by design — just enough to render a list
 * item and rebuild the place route; the full record is re-fetched on click.
 */
export interface RecentPlaceEntry {
  /** `Place.id` — feeds `getPlaceRoute()` for navigation. */
  id: string
  title: string
  subtitle?: string
  icon?: string
  iconPack?: IconPack
  /** Drives the display colour via `getCategoryColor` at render time. */
  category?: PlaceCategory
  lat?: number
  lng?: number
  /** Set for a transit line, which renders its route bullet instead of an icon. */
  bullet?: RouteBulletStyle
  at: number // epoch ms
}

/**
 * Stable identity for a recent search, in one key space across all three kinds
 * so they never collide even when they share a label ("Cafe" the category vs
 * "cafe" the typed query). Used to dedupe the stored list, to dedupe recents
 * against live palette results, and to key the dashboard's recents list.
 */
export function recentSearchIdentity(e: RecentSearchEntry): string {
  if (e.kind === 'category' && e.categoryId) return `category:${e.categoryId}`
  if (e.kind === 'brand' && e.brandKey) return `brand:${e.brandKey}`
  if (e.kind === 'ask') return `ask:${e.query.trim().toLowerCase()}`
  return `text:${e.query.trim().toLowerCase()}`
}

/** Stable identity for a recently-viewed place — the same key space as above. */
export function recentPlaceIdentity(e: RecentPlaceEntry): string {
  return `place:${e.id}`
}

/** Build a compact recent-place entry from a resolved (possibly partial) place. */
export function toRecentPlaceEntry(place: Partial<Place>, untitled: string): RecentPlaceEntry | null {
  if (!place.id) return null

  const named = place.name?.value ?? null
  const address = formatAddress(place as Place)
  const center = place.geometry?.value?.center
  const coordLabel =
    center && Number.isFinite(center.lat) && Number.isFinite(center.lng)
      ? `${center.lat.toFixed(4)}, ${center.lng.toFixed(4)}`
      : undefined

  const title = named || address || coordLabel || untitled
  const subtitle = named
    ? address || undefined
    : place.description?.value || undefined

  return {
    id: place.id,
    title,
    subtitle,
    icon: place.icon?.icon,
    iconPack: place.icon?.iconPack,
    category: place.icon?.category,
    lat: center?.lat,
    lng: center?.lng,
    at: Date.now(),
  }
}
