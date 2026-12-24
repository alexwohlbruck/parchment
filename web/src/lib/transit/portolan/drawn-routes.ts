import { bulletId } from './expressions'
import type { PortolanDrawnRoute, PortolanDrawnStop } from './portolan-transit.types'

const DRAWN_DEFAULT_HEX = '007CBF'
/** A bullet label longer than this is a name, not a bullet. */
const MAX_BULLET_LABEL = 8

/** A colour as bare upper-case hex, or the default line colour when it isn't one. */
export function drawnHex(color: string | null | undefined): string {
  const hex = String(color ?? '').replace(/^#/, '').toUpperCase()
  return /^[0-9A-F]{6}$/.test(hex) ? hex : DRAWN_DEFAULT_HEX
}

/** The bullets a stop's label carries: names are too long for one. */
export function drawnBullets(stop: PortolanDrawnStop): PortolanDrawnStop['bullets'] {
  return stop.bullets.filter(b => b.label && b.label.length <= MAX_BULLET_LABEL)
}

/** The routes with something to draw: stops, or a line of at least two points. */
export function drawableRoutes(routes: PortolanDrawnRoute[] | null | undefined): PortolanDrawnRoute[] {
  return routes?.filter(r => r.stops.length || (r.coordinates?.length ?? 0) >= 2) ?? []
}

/** Changes whenever anything drawn for the routes would. */
export function drawnRoutesSignature(routes: PortolanDrawnRoute[]): string {
  return routes
    .map(r =>
      [
        drawnHex(r.color),
        r.coordinates?.length ?? 0,
        r.coordinates?.[0]?.join(',') ?? '',
        r.stops
          .map(s => `${s.name}@${s.lng},${s.lat}:${s.bullets.map(b => `${b.label}/${b.color ?? ''}/${b.shape ?? ''}`).join('+')}`)
          .join(';'),
      ].join('|'),
    )
    .join('#')
}

/** The lines to draw, for the routes that bring their own geometry. */
export function drawnLines(routes: PortolanDrawnRoute[] | null): { coordinates: [number, number][]; color: string }[] {
  return (routes ?? [])
    .filter(r => (r.coordinates?.length ?? 0) >= 2)
    .map(r => ({ coordinates: r.coordinates!, color: `#${drawnHex(r.color)}` }))
}

/**
 * The drawn routes' stops as station features: a dot in the line's colour and a labelled
 * station each, shaped like the tiles' own so every station layer treats them the same.
 * `rows` counts the lines a name wraps to.
 */
export function drawnStationFeatures(routes: PortolanDrawnRoute[] | null, rows: (name: string) => number): any[] {
  if (!routes) return []
  const out: any[] = []
  for (const route of routes) {
    const hex = drawnHex(route.color)
    route.stops.forEach((stop, i) => {
      const geometry = { type: 'Point', coordinates: [stop.lng, stop.lat] }
      const terminus = i === 0 || i === route.stops.length - 1
      out.push({
        type: 'Feature',
        geometry,
        properties: { ftype: 'marker', icon: `dots-${hex}@0`, bearing: 0, nmarkers: 1 },
      })
      const ids: string[] = []
      for (const b of drawnBullets(stop)) {
        const id = bulletId(b.label, drawnHex(b.color), b.shape ?? '')
        if (!ids.includes(id)) ids.push(id)
      }
      out.push({
        type: 'Feature',
        geometry,
        properties: {
          ftype: 'station',
          name: stop.name,
          nmarkers: 1,
          rank: 0,
          imp: terminus ? 1 : 0,
          ...(ids.length ? { brow: 'row-' + ids.join('|') } : {}),
          nrows: rows(stop.name),
        },
      })
    })
  }
  return out
}
