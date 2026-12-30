// Sets TestFlight's "What to Test" for an uploaded build through the App Store Connect API (docs/native/release.md).
//   ASC_KEY_ID=… ASC_ISSUER_ID=… ASC_KEY_PATH=AuthKey.p8 \
//   bun scripts/native/testflight-notes.ts --bundle app.parchment --version 0.28.11 --build 10028110 --notes notes.txt \
//     [--platform IOS|MAC_OS]
// Waits for the build to appear after upload, which takes a few minutes.
import { createPrivateKey, sign } from 'node:crypto'
import { readFileSync } from 'node:fs'

const API = 'https://api.appstoreconnect.apple.com/v1'
const LOCALE = 'en-US'
/** TestFlight's limit on "What to Test". */
export const WHATS_NEW_LIMIT = 4000

const base64url = (data: string | Buffer) => Buffer.from(data).toString('base64url')

/** An ES256 App Store Connect token, valid for 20 minutes from `now` (seconds). */
export function ascToken(keyId: string, issuerId: string, pem: string, now = Math.floor(Date.now() / 1000)): string {
  const header = base64url(JSON.stringify({ alg: 'ES256', kid: keyId, typ: 'JWT' }))
  const payload = base64url(JSON.stringify({ iss: issuerId, iat: now, exp: now + 20 * 60, aud: 'appstoreconnect-v1' }))
  const signature = sign('sha256', Buffer.from(`${header}.${payload}`), {
    key: createPrivateKey(pem),
    dsaEncoding: 'ieee-p1363',
  })
  return `${header}.${payload}.${base64url(signature)}`
}

/** The build to annotate. The iPhone and Mac uploads share a version and build number, so the platform tells them apart. */
export function buildQuery(appId: string, version: string, build: string, platform = 'IOS'): string {
  const filters = { app: appId, version: build, 'preReleaseVersion.version': version, 'preReleaseVersion.platform': platform }
  return `/builds?${Object.entries(filters).map(([key, value]) => `filter[${key}]=${encodeURIComponent(value)}`).join('&')}&limit=1`
}

type Resource = { id: string; attributes: Record<string, unknown> }

async function main() {
  const args = process.argv.slice(2)
  const arg = (name: string) => {
    const value = args[args.indexOf(`--${name}`) + 1]
    if (!args.includes(`--${name}`) || !value) throw new Error(`--${name} is required`)
    return value
  }
  const env = (name: string) => process.env[name] || (() => { throw new Error(`${name} is not set`) })()
  const pem = readFileSync(env('ASC_KEY_PATH'), 'utf8')
  const notes = readFileSync(arg('notes'), 'utf8').trim().slice(0, WHATS_NEW_LIMIT)
  const timeoutMs = Number(args.includes('--timeout') ? arg('timeout') : 1800) * 1000

  async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
    const res = await fetch(`${API}${path}`, {
      ...init,
      headers: { Authorization: `Bearer ${ascToken(env('ASC_KEY_ID'), env('ASC_ISSUER_ID'), pem)}`, 'Content-Type': 'application/json' },
    })
    if (!res.ok) throw new Error(`${init.method ?? 'GET'} ${path}: ${res.status} ${await res.text()}`)
    return (await res.json()) as T
  }

  const apps = await api<{ data: Resource[] }>(`/apps?filter[bundleId]=${encodeURIComponent(arg('bundle'))}`)
  const app = apps.data[0] ?? (() => { throw new Error(`No App Store Connect app for ${arg('bundle')}`) })()

  const query = buildQuery(app.id, arg('version'), arg('build'), args.includes('--platform') ? arg('platform') : undefined)
  const deadline = Date.now() + timeoutMs
  let build: Resource | undefined
  while (!(build = (await api<{ data: Resource[] }>(query)).data[0])) {
    if (Date.now() > deadline) throw new Error(`Build ${arg('version')} (${arg('build')}) did not appear in App Store Connect`)
    console.log('Waiting for the build to appear in App Store Connect…')
    await Bun.sleep(30_000)
  }

  const localizations = await api<{ data: Resource[] }>(`/builds/${build.id}/betaBuildLocalizations`)
  const existing = localizations.data.find(l => l.attributes.locale === LOCALE)
  if (existing) {
    await api(`/betaBuildLocalizations/${existing.id}`, {
      method: 'PATCH',
      body: JSON.stringify({ data: { type: 'betaBuildLocalizations', id: existing.id, attributes: { whatsNew: notes } } }),
    })
  } else {
    await api('/betaBuildLocalizations', {
      method: 'POST',
      body: JSON.stringify({
        data: {
          type: 'betaBuildLocalizations',
          attributes: { locale: LOCALE, whatsNew: notes },
          relationships: { build: { data: { type: 'builds', id: build.id } } },
        },
      }),
    })
  }
  console.log(`What to Test set for ${arg('version')} (${arg('build')}), ${notes.length} characters`)
}

if (import.meta.main) await main()
