import { FIXTURE_DOTS_LAYER, FIXTURE_LAYER } from '@/lib/map-style/fixture-layers'
import { INDOOR_FIXTURE_LAYER } from '@/lib/map-style/indoor-layers'

/** Basemap labels a driver still reads while navigating: places, roads and water. */
const KEPT_SOURCE_LAYERS = new Set(['place', 'transportation_name', 'transportation', 'water_name', 'label'])

export interface DeclutterLayer {
  id: string
  type: string
  sourceLayer?: string
}

/** As Apple and Google Maps do while navigating: points of interest, stations, bike share and pins give way to the road. */
export function guidanceHiddenLayers(layers: readonly DeclutterLayer[]): string[] {
  return layers
    .filter(l => l.type === 'symbol' && !l.id.startsWith('guidance') && !KEPT_SOURCE_LAYERS.has(l.sourceLayer ?? ''))
    .map(l => l.id)
}

/** Entrance, lift and door signs, which mark the way through a station. */
const STATION_STEP_LAYERS = new Set([FIXTURE_DOTS_LAYER, FIXTURE_LAYER, INDOOR_FIXTURE_LAYER])

/** Whether a decluttered layer stays muted: the fixture signs come back for a station step. */
export const mutedWhileGuiding = (id: string, stationStep: boolean) => !(stationStep && STATION_STEP_LAYERS.has(id))
