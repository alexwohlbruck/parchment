export type Method = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'

export interface Context {
  req: Request
  url: URL
  params: Record<string, string>
  query: URLSearchParams
  body: any
  /** The origin the app reached this server on, for URLs it must fetch back. */
  origin: string
}

export type Handler = (ctx: Context) => unknown

/** Returned by a handler that has no fixture for this request, so it falls through to the upstream proxy. */
export const PASS = Symbol('pass')

export interface Route {
  method: Method
  path: string
  handler: Handler
}

const route = (method: Method) => (path: string, handler: Handler): Route => ({ method, path, handler })
export const get = route('GET')
export const post = route('POST')
export const put = route('PUT')
export const patch = route('PATCH')
export const del = route('DELETE')

/** `:name` matches one segment, a trailing `*` the rest of the path. */
export function match(pattern: string, path: string): Record<string, string> | null {
  const want = pattern.split('/').filter(Boolean)
  const have = path.split('/').filter(Boolean)
  const params: Record<string, string> = {}
  for (let i = 0; i < want.length; i++) {
    const part = want[i]
    if (part === '*') {
      params['*'] = have.slice(i).map(decodeURIComponent).join('/')
      return params
    }
    if (i >= have.length) return null
    if (part.startsWith(':')) params[part.slice(1)] = decodeURIComponent(have[i])
    else if (part !== have[i]) return null
  }
  return want.length === have.length ? params : null
}

export function find(routes: Route[], method: string, path: string): { route: Route; params: Record<string, string> } | null {
  for (const route of routes) {
    if (route.method !== method) continue
    const params = match(route.path, path)
    if (params) return { route, params }
  }
  return null
}
