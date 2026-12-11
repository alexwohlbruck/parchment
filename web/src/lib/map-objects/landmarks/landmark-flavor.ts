/**
 * The landmarks' flavor through the plants' year. Kept apart from `landmarks.ts`, which the style builder
 * imports, because the seasons reach back into the builder through the forest objects.
 */
import type { FlavorId } from '@/lib/map-style/tokens'
import type { MapStyleId } from '@/types/map.types'
import { objectPalette } from '@/lib/map-objects/object-palette'
import { rampAt, seasonRamps } from '@/lib/map-objects/seasons'
import { baseGroundColor, groundColor } from '@/lib/map-style/seasonal-ground'
import { landmarkFlavor, type LandmarkFlavor } from './landmarks'

/** A flavor for one map style at a point in the plants' year: the object layer's leaves and the basemap's grass, in season with `seasons`. */
export function seasonalLandmarkFlavor(flavor: FlavorId, style: MapStyleId | undefined, seasons: boolean, year: number): LandmarkFlavor {
  const leaves = Object.entries(seasonRamps(flavor, seasons)).flatMap(([role, ramp]) =>
    [[role, rampAt(ramp, year, 0).color], [`${role}-alt`, rampAt(ramp, year, 1).color]])
  const grass = seasons ? groundColor('Grass', flavor, year, style) : baseGroundColor('Grass', flavor, style)
  return landmarkFlavor(flavor, style, { ...objectPalette(flavor), ...Object.fromEntries(leaves) }, grass)
}
