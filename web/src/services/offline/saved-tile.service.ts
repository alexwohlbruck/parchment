import { OFFLINE_CACHE, offlineCacheKey } from '@/lib/offline/offline-cache-key'
import { onlyLayers, savedTileFor } from '@/lib/offline/ressel-area'
import { RESSEL_CACHE } from '@/lib/map/ressel/kept-module'

/** What this device saved of a file the Ressel engine asks the tile server for. */
export async function savedForRessel(tileRoot: string, url: string): Promise<Response | undefined> {
  if (typeof caches === 'undefined') return undefined
  const direct = (await caches.match(offlineCacheKey(url), { cacheName: OFFLINE_CACHE }))
    ?? (await caches.match(url, { cacheName: RESSEL_CACHE }))
  if (direct) return direct
  const elsewhere = savedTileFor(tileRoot, url)
  for (const address of elsewhere?.urls ?? []) {
    const saved = await caches.match(offlineCacheKey(address), { cacheName: OFFLINE_CACHE })
    if (!saved) continue
    if (!elsewhere?.layers || saved.status !== 200) return saved
    return new Response(onlyLayers(new Uint8Array(await saved.arrayBuffer()), elsewhere.layers), { headers: saved.headers })
  }
  return undefined
}
