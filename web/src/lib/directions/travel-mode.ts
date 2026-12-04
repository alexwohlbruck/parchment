export type ServerRouteMode = 'walking' | 'cycling' | 'driving'

const SERVER_ROUTE_MODES: Record<string, ServerRouteMode> = {
  walking: 'walking',
  cycling: 'cycling',
  biking: 'cycling',
  driving: 'driving',
}

/** The planner says `biking`; everything client-side says `cycling`. */
export function canonicalMode(mode: string): string {
  return mode === 'biking' ? 'cycling' : mode
}

export function serverRouteMode(mode: string): ServerRouteMode | undefined {
  return SERVER_ROUTE_MODES[mode]
}

export function isServerRouteMode(mode: string): boolean {
  return mode in SERVER_ROUTE_MODES
}
