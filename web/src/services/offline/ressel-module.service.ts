import { api } from '@/lib/api'
import { toSavedResponse } from '@/lib/offline/offline-cache-key'
import { RESSEL_CACHE, buildOf, keptKey } from '@/lib/map/ressel/kept-module'
import { askForRessel, keptBuild, setKeptBuild, type ServedModule } from '@/lib/map/ressel/load-ressel'

const MODEL_PACK = 'objects/models'
/** Trees, lamps and benches: one file, about this many bytes. */
const MODEL_PACK_BYTES = 1_800_000

/** Counts up when the engine is taken off the device, so a download still under way does not put it back. */
let forgotten = 0

const absolute = (path: string) => new URL(path, location.origin).href

const bytesOf = ({ files }: ServedModule) => files?.length ? files.reduce((sum, file) => sum + file.bytes, MODEL_PACK_BYTES) : 0

/** Bytes the device has yet to fetch before the engine starts without a network. */
export async function resselModuleBytes(): Promise<number> {
  const module = await askForRessel()
  return !module || buildOf(module.path) === keptBuild() ? 0 : bytesOf(module)
}

async function keep(cache: Cache, url: string, key: string, signal?: AbortSignal): Promise<Response> {
  const saved = await toSavedResponse(await fetch(url, { signal }))
  if (saved?.status !== 200) throw new Error(`Could not keep ${key}`)
  await cache.put(key, saved.clone())
  return saved
}

/** The models have a new name with each new pack, which a file beside them tells. */
async function keepModels(cache: Cache, tileRoot: string, signal?: AbortSignal): Promise<string[]> {
  const index = `${tileRoot}/${MODEL_PACK}`
  const { file } = (await (await fetch(index, { signal })).json()) as { file: string }
  const pack = `${index}/${file}`
  if (!(await cache.match(pack))) await keep(cache, pack, pack, signal)
  await keep(cache, index, index, signal)
  return [index, pack]
}

/**
 * Keeps the build the server uses now, and drops the one before it once the new
 * one is complete. `tileRoot` has no trailing slash.
 */
export async function keepRessel(tileRoot: string, signal?: AbortSignal): Promise<void> {
  const started = forgotten
  const module = await askForRessel()
  const build = module && buildOf(module.path)
  if (!module?.files?.length || !build || forgotten !== started) return
  const cache = await caches.open(RESSEL_CACHE)
  const entry = absolute(module.path)
  const wanted = module.files.map(({ name }) => new URL(name, entry).href)
  try {
    for (const url of wanted) {
      if (forgotten !== started) return
      if (!(await cache.match(keptKey(url)))) await keep(cache, url, keptKey(url), signal)
    }
    const needed = new Set([...wanted.map(keptKey), ...(await keepModels(cache, tileRoot, signal))])
    if (forgotten !== started) return
    setKeptBuild(build)
    for (const request of await cache.keys()) if (!needed.has(request.url)) await cache.delete(request)
  } finally {
    if (forgotten !== started) await forgetRessel()
  }
}

/** Takes the engine off this device. */
export async function forgetRessel(): Promise<void> {
  forgotten++
  setKeptBuild(null)
  if (typeof caches !== 'undefined') await caches.delete(RESSEL_CACHE)
}
