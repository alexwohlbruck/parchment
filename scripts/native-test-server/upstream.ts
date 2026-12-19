export const UPSTREAM = 'https://api.parchment.app'

/** Public, read-only data with no account behind it: map tiles, styles, glyphs, sprites and place data. */
const PUBLIC_READS = [
  /^\/proxy\//,
  /^\/data\//,
  /^\/environment\//,
  /^\/weather/,
  /^\/transit\//,
  /^\/gbfs\//,
  /^\/places\//,
  /^\/search/,
  /^\/geocoding\//,
  /^\/osm\/presets/,
]

export function isPublicRead(method: string, path: string): boolean {
  return (method === 'GET' || method === 'HEAD') && PUBLIC_READS.some((pattern) => pattern.test(path))
}

/** A production computation that reads no account data, such as a route plan; null when it fails. */
export async function computeUpstream(path: string, body: unknown): Promise<any | null> {
  try {
    const res = await fetch(UPSTREAM + path, {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'user-agent': 'parchment-native-test-server' },
      body: JSON.stringify(body),
    })
    return res.ok ? await res.json() : null
  } catch {
    return null
  }
}

const FORWARDED_HEADERS = ['accept', 'accept-language', 'range', 'if-none-match', 'if-modified-since']

/** A read-only search that takes a POST body, such as `POST /search/category`; sent with no token or cookies. */
export async function upstreamSearch(path: string, body: unknown): Promise<Response> {
  try {
    const res = await fetch(UPSTREAM + path, {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'user-agent': 'parchment-native-test-server' },
      body: JSON.stringify(body),
    })
    return new Response(res.body, { status: res.status === 401 ? 404 : res.status, headers: { 'content-type': 'application/json' } })
  } catch {
    return Response.json({ message: 'Upstream unreachable' }, { status: 502 })
  }
}

/** Never sends the app's token or cookies upstream, and never anything but a GET or HEAD. */
export async function proxy(req: Request, url: URL): Promise<Response> {
  const headers = new Headers({ 'user-agent': 'parchment-native-test-server' })
  for (const name of FORWARDED_HEADERS) {
    const value = req.headers.get(name)
    if (value) headers.set(name, value)
  }
  try {
    const res = await fetch(UPSTREAM + url.pathname + url.search, { method: req.method, headers, redirect: 'follow' })
    const out = new Headers(res.headers)
    out.delete('content-encoding')
    out.delete('content-length')
    out.delete('set-cookie')
    // A 401 here would sign the app out of the stand-in, which accepts every token.
    const status = res.status === 401 ? 404 : res.status
    return new Response(res.body, { status, headers: out })
  } catch {
    return Response.json({ message: 'Upstream unreachable' }, { status: 502 })
  }
}
