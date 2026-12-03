/**
 * The merged portolan pyramids: city systems in one, rail that crosses
 * countries in another, so the map carries a source per tier instead of one
 * per feed. Feeds left out of both keep their own pyramid.
 */
import type { PortolanIndexEntry, PortolanMergedTileJSON } from '@/types/portolan.types'

/** The pseudo feed keys the merged pyramids are served and mounted under. */
export const MERGED_TIERS = ['_local', '_intercity'] as const

export const isMergedTier = (feed: string) => (MERGED_TIERS as readonly string[]).includes(feed)

/** A merged pyramid's tile template, before any elevation query. */
export function mergedTileTemplate(base: string, tier: string, version?: string): string {
  const url = `${base}/${tier}/{z}/{x}/{y}.mvt`
  return version ? `${url}?v=${encodeURIComponent(version)}` : url
}

/** The feeds that still need a pyramid of their own. */
export function perFeedRegions(
  regions: PortolanIndexEntry[],
  merged: Array<Pick<PortolanMergedTileJSON, 'feeds'>>,
): PortolanIndexEntry[] {
  const inMerged = new Set(merged.flatMap(m => m.feeds))
  if (!inMerged.size) return regions
  return regions.filter(r => !inMerged.has(r.feed))
}

/** The feed a tile feature belongs to: its own `_feed` tag in a merged
 *  pyramid, else the feed whose pyramid it came from. */
export function featureFeed(props: Record<string, unknown> | null | undefined, sourceFeed: string): string {
  const own = props?._feed
  return typeof own === 'string' && own ? own : sourceFeed
}

/** A manifest the client can draw from, or null for anything malformed. */
export function parseMergedTileJSON(json: unknown): PortolanMergedTileJSON | null {
  const j = json as Partial<PortolanMergedTileJSON> | null
  if (!j || !Array.isArray(j.feeds)) return null
  const feeds = j.feeds.filter((f): f is string => typeof f === 'string' && !!f)
  if (!feeds.length) return null
  return {
    feeds,
    minzoom: typeof j.minzoom === 'number' ? j.minzoom : 0,
    maxzoom: typeof j.maxzoom === 'number' ? j.maxzoom : 15,
    ...(Array.isArray(j.bounds) && j.bounds.length === 4 ? { bounds: j.bounds } : {}),
    ...(typeof j.version === 'string' && j.version ? { version: j.version } : {}),
  }
}
