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
