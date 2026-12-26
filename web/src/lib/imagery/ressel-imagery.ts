import type { ImagerySource } from '@/lib/imagery/imagery-stack'
import type { ResselImagery } from '@/types/ressel.types'

const number = (value: unknown) => (typeof value === 'number' ? value : undefined)

function toneOf(paint: Record<string, unknown>): ResselImagery['tone'] {
  const low = number(paint['raster-brightness-min'])
  const high = number(paint['raster-brightness-max'])
  return {
    opacity: number(paint['raster-opacity']),
    hue: number(paint['raster-hue-rotate']),
    saturation: number(paint['raster-saturation']),
    contrast: number(paint['raster-contrast']),
    ...((low ?? high) !== undefined && { brightness: [low ?? 0, high ?? 1] }),
  }
}

/** The stack's rasters for Ressel, top first. It draws no 3D tiles, and no source that only names a TileJSON. */
export function resselImagery(stack: readonly ImagerySource[]): ResselImagery[] {
  return stack.flatMap(entry => {
    if (entry.kind !== 'raster' || !entry.source.tiles?.length) return []
    const { tiles, tileSize = 512, minzoom, maxzoom, bounds, scheme, attribution } = entry.source
    return [{
      // The engine clones what it is given, which a reactive list refuses.
      tiles: [...tiles],
      tileSize,
      minZoom: minzoom,
      maxZoom: maxzoom,
      ...(bounds && { bounds: { west: bounds[0], south: bounds[1], east: bounds[2], north: bounds[3] } }),
      scheme,
      credit: attribution,
      ...(entry.paint && { tone: toneOf(entry.paint) }),
    }]
  })
}
