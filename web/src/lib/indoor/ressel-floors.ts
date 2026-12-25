import type { IndoorFocus } from '@/lib/indoor/indoor-venue'
import type { ResselIndoorState } from '@/types/ressel.types'

/** Ressel's venue in view, as the floor picker reads it: top floor first. */
export function floorFocus({ venue, floor }: ResselIndoorState): IndoorFocus {
  if (!venue) return null
  return {
    venue: {
      id: venue.id,
      name: venue.name || undefined,
      levels: venue.floors.map(({ floor: level, name }) => ({ level, name })).sort((a, b) => b.level - a.level),
      // Below ground stands for the outside, which only says how it opens.
      defaultLevel: venue.opensOn ?? -1,
      buildings: venue.buildings,
    },
    level: floor,
  }
}
