/**
 * Loads one Google 3D Tiles root and a few files beneath it through a proxy at
 * `<server>/proxy/google/3dtiles/`, resolving children the way the engine does.
 * Spends one root session. Usage: bun google-3d-check.ts <server> [max requests]
 */

const server = (Bun.argv[2] ?? 'http://localhost:8797').replace(/\/$/, '')
const maxRequests = Number(Bun.argv[3] ?? 8)
const base = `${server}/proxy/google/3dtiles/`
const headers = { authorization: 'Bearer native-test-session' }

let session: string | null = null
let requests = 0

/** Google's `/v1/3dtiles/…` paths go to the proxy beside the root, carrying the first session seen. */
function proxied(uri: string, from = base): string {
  let url = new URL(uri, from)
  if (url.pathname.startsWith('/v1/3dtiles/')) url = new URL(url.pathname.slice('/v1/3dtiles/'.length) + url.search, base)
  session ??= url.searchParams.get('session')
  if (session && !url.searchParams.has('session')) url.searchParams.set('session', session)
  return url.toString()
}

async function load(url: string) {
  requests++
  const res = await fetch(url, { headers })
  const body = new Uint8Array(await res.arrayBuffer())
  const path = new URL(url).pathname.replace('/proxy/google/3dtiles/', '')
  console.log(`${res.status} ${path.slice(0, 70)} ${body.length} B, cache-control: ${res.headers.get('cache-control')}, etag: ${res.headers.get('etag') ? 'yes' : 'no'}`)
  if (!res.ok) throw new Error(`${res.status} on ${path}`)
  return { url, body, json: path.endsWith('.json') ? JSON.parse(new TextDecoder().decode(body)) : null }
}

const queue = [proxied(`${base}root.json`)]
const credits = new Set<string>()
while (queue.length && requests < maxRequests) {
  const file = await load(queue.shift()!)
  if (file.json) {
    const visit = (tile: any) => {
      if (tile.content?.uri) queue.push(proxied(tile.content.uri, file.url))
      tile.children?.forEach(visit)
    }
    visit(file.json.root)
  } else {
    const text = new TextDecoder().decode(file.body)
    for (const match of text.matchAll(/"copyright"\s*:\s*"([^"]+)"/g)) match[1].split(';').forEach((c) => credits.add(c.trim()))
  }
}

console.log(`${requests} requests, 1 root session; credits: ${[...credits].join('; ') || 'none read'}`)
const report = await fetch(`${server}/__test/photorealistic`).then((r) => r.json()).catch(() => null)
if (report) console.log(`proxy: ${report.source}, ${report.requests} tile requests, ${report.googleRoots}/${report.googleRootLimit} root sessions`)
