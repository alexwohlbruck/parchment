// The Ressel module kept on the device, for accounts that saved an area with it. Its real
// address holds a pass that runs out, so it is kept under one that names only the build.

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
