// Prints the build number for the next native upload: the one deploy.sh stamped, or one above the highest the store
// already holds, whichever is larger. Testing builds and releases share one sequence this way (docs/native/release.md).
//   ASC_KEY_ID=… ASC_ISSUER_ID=… ASC_KEY_PATH=… bun scripts/native/build-number.ts app-store --bundle app.parchment --floor 10029000
//   GOOGLE_PLAY_SERVICE_ACCOUNT_JSON=… bun scripts/native/build-number.ts play --package app.parchment --floor 10029000
// For Play it prints the phone's code; the Wear OS bundle takes that plus WEAR_VERSION_CODE_OFFSET.
import { readFileSync } from 'node:fs'
import { readPlayApp, versionCodes } from './google-play'
import { ascToken } from './testflight-notes'

/** Matches deploy.sh, which keeps every Wear OS code this far above the phone's. */
export const WEAR_VERSION_CODE_OFFSET = 10_000_000

/** Numeric build numbers only: the retired Tauri app uploaded builds numbered like `0.28.11`. */
export function nextBuildNumber(floor: number, existing: (string | number)[]): number {
  const numbers = existing.map(String).filter(n => /^\d+$/.test(n)).map(Number)
  return Math.max(floor, ...numbers.map(n => n + 1))
}

/** The next phone version code, counting each Wear OS code as the phone code it was paired with. */
export function nextPhoneVersionCode(floor: number, codes: number[]): number {
  const phoneEquivalents = codes.map(c => (c >= 2 * WEAR_VERSION_CODE_OFFSET ? c - WEAR_VERSION_CODE_OFFSET : c))
  return nextBuildNumber(floor, phoneEquivalents)
}

async function appStoreBuildNumbers(bundleId: string): Promise<string[]> {
  const env = (name: string) => process.env[name] || (() => { throw new Error(`${name} is not set`) })()
  const pem = readFileSync(env('ASC_KEY_PATH'), 'utf8')
  const get = async <T>(url: string): Promise<T> => {
    const res = await fetch(url, { headers: { Authorization: `Bearer ${ascToken(env('ASC_KEY_ID'), env('ASC_ISSUER_ID'), pem)}` } })
    if (!res.ok) throw new Error(`GET ${url}: ${res.status} ${await res.text()}`)
    return (await res.json()) as T
  }
  type Page = { data: { id: string; attributes: { version: string } }[]; links: { next?: string } }
  const apps = await get<Page>(`https://api.appstoreconnect.apple.com/v1/apps?filter[bundleId]=${encodeURIComponent(bundleId)}`)
  const app = apps.data[0] ?? (() => { throw new Error(`No App Store Connect app for ${bundleId}`) })()
  const versions: string[] = []
  let next: string | undefined = `https://api.appstoreconnect.apple.com/v1/builds?filter[app]=${app.id}&fields[builds]=version&limit=200`
  while (next) {
    const page: Page = await get<Page>(next)
    versions.push(...page.data.map(b => b.attributes.version))
    next = page.links.next
  }
  return versions
}

async function main() {
  const [store, ...args] = process.argv.slice(2)
  const arg = (name: string) => {
    const value = args[args.indexOf(`--${name}`) + 1]
    if (!args.includes(`--${name}`) || !value) throw new Error(`--${name} is required`)
    return value
  }
  const floor = Number(arg('floor'))
  if (store === 'app-store') {
    console.log(nextBuildNumber(floor, await appStoreBuildNumbers(arg('bundle'))))
  } else if (store === 'play') {
    const app = await readPlayApp(arg('package'))
    const codes = versionCodes(app.bundles, app.apks, app.tracks)
    console.log(nextPhoneVersionCode(floor, codes))
  } else {
    throw new Error('Usage: build-number.ts app-store|play …')
  }
}

if (import.meta.main) await main()
