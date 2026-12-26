import type { ResselMap, ResselTransit, ResselTransitHour } from '@/types/ressel.types'
import type { PortolanDrawnRoute, PortolanTripLeg } from '@/lib/transit/portolan/portolan-transit.types'
import type { StopService } from '@/lib/transit/portolan/station-symbols'
import { drawnBullets, drawnHex } from '@/lib/transit/portolan/drawn-routes'

/** What the app wants of the network, whichever engine draws it. */
export interface NetworkWishes {
  /** Portolan's token of the one line brought forward. */
  route: string | null
  /** Where that line stops and runs today, when it is not as the tiles have it. */
  routeStops: [number, number][] | null
  routePath: [number, number][] | null
  routeColor: string | null
  dimmed: boolean
  hidden: boolean
  legs: PortolanTripLeg[] | null
  drawn: PortolanDrawnRoute[] | null
  boards: StopService | null
  /** Null shows every line, whenever it runs. */
  time: Date | null
  classesOff: Set<string>
}

const hourOf = (date: Date): ResselTransitHour => ({ day: (date.getDay() + 6) % 7, hour: date.getHours() })

/** `byMap` leaves the hour to an engine that knows the map's time, and with it the hour where each network runs. */
const viewOf = (wishes: NetworkWishes, classes: readonly string[], now: Date, byMap: boolean) => ({
  visible: !wishes.hidden,
  modes: classes.filter(name => !wishes.classesOff.has(name)),
  at: wishes.time && (byMap ? 'time' as const : hourOf(wishes.time)),
  now: byMap ? 'time' as const : hourOf(wishes.time ?? now),
  network: wishes.dimmed ? 'faint' as const : 'full' as const,
  legs: wishes.legs,
  boards: wishes.boards && Object.fromEntries([...wishes.boards].map(([stop, routes]) => [stop, [...routes]])),
})

const focusOf = ({ route, routeStops, routePath, routeColor }: NetworkWishes) => route
  ? {
      route,
      ...(routeStops && { stops: routeStops }),
      ...(routePath && { path: routePath, ...(routeColor && { color: `#${drawnHex(routeColor)}` }) }),
    }
  : null

const drawnOf = ({ drawn }: NetworkWishes) => (drawn ?? []).map(route => ({
  color: `#${drawnHex(route.color)}`,
  ...(route.coordinates && { path: route.coordinates }),
  stops: route.stops.map(stop => ({
    name: stop.name,
    at: [stop.lng, stop.lat] as [number, number],
    lines: drawnBullets(stop).map(({ label, color, shape }) => ({ label, color: `#${drawnHex(color)}`, ...(shape && { shape }) })),
  })),
}))

/** Portolan's network drawn by Ressel, which fetches the tiles and letters the stops itself. */
export class ResselNetwork {
  private readonly transit: ResselTransit
  private told = { view: '', focus: 'null', drawn: '[]' }

  constructor(readonly engine: ResselMap, tiles: string, private readonly classes: readonly string[]) {
    this.transit = engine.transit!({ tiles, visible: false })
  }

  /** Hands on what is different since the last time. */
  update(wishes: NetworkWishes, now = new Date()) {
    this.tell('drawn', drawnOf(wishes), routes => this.transit.draw(routes))
    this.tell('focus', focusOf(wishes), focus => this.transit.focus(focus))
    this.tell('view', viewOf(wishes, this.classes, now, !!this.engine.time), view => this.transit.show(view))
  }

  private tell<T>(part: keyof ResselNetwork['told'], wish: T, tell: (wish: T) => void) {
    const text = JSON.stringify(wish)
    if (text === this.told[part]) return
    this.told[part] = text
    tell(wish)
  }

  token(route: string, along: [number, number][]): string | null {
    return this.transit.token(route, along) ?? null
  }

  refresh() {
    this.transit.refresh()
  }

  remove() {
    this.transit.remove()
  }
}
