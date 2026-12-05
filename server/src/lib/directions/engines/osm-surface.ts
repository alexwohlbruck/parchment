import type { SurfaceCategory } from '../../../types/unified-routing.types'

const SURFACE_CATEGORY: Record<string, SurfaceCategory> = {
  asphalt: 'paved_smooth',
  concrete: 'paved_smooth',
  paved: 'paved',
  paving_stones: 'paved',
  sett: 'paved_rough',
  cobblestone: 'paved_rough',
  'cobblestone:flattened': 'paved_rough',
  unhewn_cobblestone: 'paved_rough',
  'concrete:plates': 'paved_rough',
  'concrete:lanes': 'paved_rough',
  metal: 'paved_rough',
  wood: 'paved_rough',
  compacted: 'compacted',
  fine_gravel: 'compacted',
  gravel: 'gravel',
  pebblestone: 'gravel',
  unpaved: 'gravel',
  dirt: 'dirt',
  earth: 'dirt',
  mud: 'dirt',
  clay: 'dirt',
  ground: 'path',
  sand: 'path',
  grass: 'path',
  grass_paver: 'path',
  woodchips: 'path',
}

/** The category for an OSM `surface` value as a routing engine reports it, in any case. */
export function surfaceCategory(surface: string | null | undefined): SurfaceCategory {
  return (surface && SURFACE_CATEGORY[surface.toLowerCase()]) || 'unknown'
}
