import type { Layer } from '@/types/map.types'

/**
 * A layer configuration whose proxied tile URLs point at `newUrl` instead of
 * `oldUrl`, or null when the layer has no proxied tiles on the old server.
 */
export function rewriteProxyTiles(
  configuration: Layer['configuration'],
  oldUrl: string,
  newUrl: string,
): Layer['configuration'] | null {
  const source = configuration.source
  if (typeof source !== 'object' || !source.tiles) return null
  const proxied = source.tiles.some(
    (tileUrl: string) => tileUrl.includes('/proxy/') && tileUrl.includes(oldUrl),
  )
  if (!proxied) return null
  return {
    ...configuration,
    source: {
      ...source,
      tiles: source.tiles.map((tileUrl: string) =>
        tileUrl.replace(oldUrl, newUrl),
      ),
    },
  }
}
