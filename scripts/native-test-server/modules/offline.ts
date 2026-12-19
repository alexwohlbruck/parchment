import { get, type Context, type Route } from '../router'
import { placesPackage, streetsPackage, timetablePackage } from '../fixtures/offline'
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

export const routes: Route[] = [
  get('/offline/places', packageRoute(({ bounds }) => placesPackage(bounds))),
  get('/offline/timetable', packageRoute(({ bounds, days }) => timetablePackage(bounds, days))),
  get('/offline/streets', packageRoute(({ bounds }) => streetsPackage(bounds))),
]
