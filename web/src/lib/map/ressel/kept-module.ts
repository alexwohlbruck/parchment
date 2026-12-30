/** Cache Storage bucket holding the module and its models. Shared with the service worker. */
export const RESSEL_CACHE = 'ressel-module'

const KEPT = 'kept'
const MODULE_FILE = /^\/engines\/ressel\/[^/]+\/([^/]+)\/(.+)$/

export const isModuleFile = (pathname: string) => MODULE_FILE.test(pathname)

/** Which build a module's path belongs to. */
export const buildOf = (path: string) => path.match(MODULE_FILE)?.[1]

export const keptPath = (build: string, file: string) => `/engines/ressel/${KEPT}/${build}/${file}`

/** Where the file at `url` is kept, whatever pass its address holds. */
export function keptKey(url: string): string {
  const { origin, pathname } = new URL(url)
  const [, build, file] = pathname.match(MODULE_FILE) ?? []
  return origin + (build ? keptPath(build, file) : pathname)
}

// /kept/ addresses belong to Cache Storage. A reachable server would return a 404 or the app shell.
export async function serveModuleFile(request: Request): Promise<Response> {
  const key = keptKey(request.url)
  const saved = () => caches.match(key, { cacheName: RESSEL_CACHE })
  if (new URL(request.url).pathname.startsWith(`/engines/ressel/${KEPT}/`)) {
    return (await saved()) ?? Response.error()
  }
  try {
    return await fetch(request)
  } catch (error) {
    const kept = await saved()
    if (kept) return kept
    throw error
  }
}
