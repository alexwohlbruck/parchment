// Read-only Google Play Developer API calls for the native release (docs/native/release.md). Every call runs inside an
// edit that is deleted afterwards, so nothing is ever committed.
//   GOOGLE_PLAY_SERVICE_ACCOUNT_JSON='{…}' bun scripts/native/google-play.ts probe --package app.parchment
//   GOOGLE_PLAY_SERVICE_ACCOUNT_JSON='{…}' bun scripts/native/google-play.ts version-codes --package app.parchment
import { createSign } from 'node:crypto'

const API = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications'
const SCOPE = 'https://www.googleapis.com/auth/androidpublisher'

type ServiceAccount = { client_email: string; private_key: string; token_uri?: string }
type Release = { name?: string; status?: string; versionCodes?: string[] }
type Track = { track: string; releases?: Release[] }

/** An RS256 assertion for Google's OAuth token endpoint, valid for an hour from `now` (seconds). */
export function serviceAccountAssertion(account: ServiceAccount, now = Math.floor(Date.now() / 1000)): string {
  const encode = (value: object) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const audience = account.token_uri ?? 'https://oauth2.googleapis.com/token'
  const unsigned = `${encode({ alg: 'RS256', typ: 'JWT' })}.${encode({ iss: account.client_email, scope: SCOPE, aud: audience, iat: now, exp: now + 3600 })}`
  const signature = createSign('RSA-SHA256').update(unsigned).sign(account.private_key, 'base64url')
  return `${unsigned}.${signature}`
}

async function accessToken(account: ServiceAccount): Promise<string> {
  const res = await fetch(account.token_uri ?? 'https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: serviceAccountAssertion(account) }),
  })
  if (!res.ok) throw new Error(`Google OAuth: ${res.status} ${await res.text()}`)
  return ((await res.json()) as { access_token: string }).access_token
}

/** Runs `read` inside a throwaway edit of `packageName`, then deletes the edit. */
export async function withEdit<T>(packageName: string, read: (get: <R>(path: string) => Promise<R>) => Promise<T>): Promise<T> {
  const json = process.env.GOOGLE_PLAY_SERVICE_ACCOUNT_JSON
  if (!json) throw new Error('GOOGLE_PLAY_SERVICE_ACCOUNT_JSON is not set')
  const token = await accessToken(JSON.parse(json))
  const call = async <R>(path: string, method = 'GET'): Promise<R> => {
    const res = await fetch(`${API}/${packageName}${path}`, { method, headers: { Authorization: `Bearer ${token}` } })
    if (!res.ok) throw new Error(`${method} ${path}: ${res.status} ${await res.text()}`)
    return (res.status === 204 ? undefined : await res.json()) as R
  }
  const edit = await call<{ id: string }>('/edits', 'POST')
  try {
    return await read(path => call(`/edits/${edit.id}${path}`))
  } finally {
    await call(`/edits/${edit.id}`, 'DELETE')
  }
}

/** Every version code Play holds for the app: uploaded bundles and APKs, and those named by any track's releases. */
export function versionCodes(bundles: { versionCode?: number }[], apks: { versionCode?: number }[], tracks: Track[]): number[] {
  const codes = [...bundles, ...apks].map(b => Number(b.versionCode))
  for (const track of tracks) for (const release of track.releases ?? []) codes.push(...(release.versionCodes ?? []).map(Number))
  return [...new Set(codes.filter(Number.isFinite))].sort((a, b) => a - b)
}

/** The app's uploaded bundles and APKs and its tracks, read inside a throwaway edit. */
export async function readPlayApp(packageName: string) {
  return withEdit(packageName, async get => {
    const [bundles, apks, tracks] = await Promise.all([
      get<{ bundles?: { versionCode?: number }[] }>('/bundles'),
      get<{ apks?: { versionCode?: number }[] }>('/apks'),
      get<{ tracks?: Track[] }>('/tracks'),
    ])
    return { bundles: bundles.bundles ?? [], apks: apks.apks ?? [], tracks: tracks.tracks ?? [] }
  })
}

async function main() {
  const [command, ...args] = process.argv.slice(2)
  const packageName = args[args.indexOf('--package') + 1]
  if (!args.includes('--package') || !packageName) throw new Error('--package is required')
  const app = await readPlayApp(packageName)
  const codes = versionCodes(app.bundles, app.apks, app.tracks)

  if (command === 'version-codes') {
    console.log(codes.join('\n'))
  } else if (command === 'probe') {
    console.log(`App ${packageName}: found, and the service account can open an edit`)
    console.log(`Bundles uploaded: ${app.bundles.length}; APKs uploaded: ${app.apks.length}`)
    console.log(`Version codes: ${codes.join(', ') || 'none'}`)
    for (const track of app.tracks) {
      const releases = (track.releases ?? []).map(r => `${r.name ?? '?'} [${r.status}] ${(r.versionCodes ?? []).join('/')}`)
      console.log(`Track ${track.track}: ${releases.join('; ') || 'no releases'}`)
    }
    const names = app.tracks.map(t => t.track)
    console.log(`Internal track: ${names.includes('internal') ? 'yes' : 'no'}`)
    console.log(`Wear OS form factor (wear:internal track): ${names.includes('wear:internal') ? 'yes' : 'no'}`)
  } else {
    throw new Error(`Unknown command ${command}; use probe or version-codes`)
  }
}

if (import.meta.main) await main()
