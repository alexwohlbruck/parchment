import { get, post, type Context, type Route } from '../router'
import { placesPackage, streetsPackage, timetablePackage } from '../fixtures/offline'
import { corridorPackage } from '../fixtures/corridor'
import type { PackageBounds } from '../../../server/src/types/offline-package.types'

const BBOX = /^-?\d+(\.\d+)?(,-?\d+(\.\d+)?){3}$/

/** The box and day count as the server validates them, or a 422 like its schema's. */
function parse({ query }: Context): { bounds: PackageBounds; days?: number } | Response {
  const bbox = query.get('bbox') ?? ''
  const days = query.has('days') ? Number(query.get('days')) : undefined
  if (!BBOX.test(bbox) || (days !== undefined && !(Number.isInteger(days) && days >= 1 && days <= 21))) {
    return Response.json({ message: 'bbox must be west,south,east,north and days 1 to 21' }, { status: 422 })
  }
  return { bounds: bbox.split(',').map(Number) as PackageBounds, days }
}

const packageRoute = (build: (request: { bounds: PackageBounds; days?: number }) => unknown) => (ctx: Context) => {
  const request = parse(ctx)
  return request instanceof Response ? request : build(request)
}

const inRange = (value: unknown, min: number, max: number) =>
  value === undefined || (typeof value === 'number' && value >= min && value <= max)

/** The corridor body as the server's schema checks it: 2 to 5000 points and radii in range. */
function corridor({ body }: Context) {
  const geometry = body?.geometry
  const valid = Array.isArray(geometry) && geometry.length >= 2 && geometry.length <= 5000
    && geometry.every((p: { lat?: unknown; lng?: unknown }) => typeof p?.lat === 'number' && typeof p?.lng === 'number')
    && inRange(body.radius, 250, 2000) && inRange(body.majorRadius, 250, 5000) && inRange(body.destinationRadius, 250, 5000)
  if (!valid) return Response.json({ message: 'geometry must be 2 to 5000 {lat, lng} points, radii in range' }, { status: 422 })
  return corridorPackage()
}

export const routes: Route[] = [
  post('/offline/corridor', corridor),
  get('/offline/places', packageRoute(({ bounds }) => placesPackage(bounds))),
  get('/offline/timetable', packageRoute(({ bounds, days }) => timetablePackage(bounds, days))),
  get('/offline/streets', packageRoute(({ bounds }) => streetsPackage(bounds))),
]
