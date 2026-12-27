import { OFFLINE_CACHE, offlineCacheKey } from '@/lib/offline/offline-cache-key'
import { onlyLayers, savedTileFor } from '@/lib/offline/ressel-area'
import { RESSEL_CACHE } from '@/lib/map/ressel/kept-module'

async function savedAt(urls: string[]): Promise<Response | undefined> {
  for (const url of urls) {
    const saved = await caches.match(offlineCacheKey(url), { cacheName: OFFLINE_CACHE })
    if (saved) return saved
  }
}

/** What this device saved of a file the Ressel engine asks the tile server for. */
export async function savedForRessel(tileRoot: string, url: string): Promise<Response | undefined> {
  if (typeof caches === 'undefined') return undefined
  const direct = (await savedAt([url])) ?? (await caches.match(url, { cacheName: RESSEL_CACHE }))
  if (direct) return direct
  const parts = await Promise.all(savedTileFor(tileRoot, url).map(async ({ urls, layers }) => ({ saved: await savedAt(urls), layers })))
  const held = parts.flatMap(({ saved, layers }) => (saved ? [{ saved, layers }] : []))
  if (held.length < 2 && !held[0]?.layers) return held[0]?.saved
  // Vector tiles one after the other are one tile with the layers of all.
  const tiles = await Promise.all(
    held.filter(({ saved }) => saved.status === 200).map(async ({ saved, layers }) => {
      const tile = new Uint8Array(await saved.arrayBuffer())
      return layers ? onlyLayers(tile, layers) : tile
    }),
  )
  if (!tiles.length) return held[0].saved
  return new Response(new Blob(tiles), { headers: { 'content-type': 'application/x-protobuf' } })
}
