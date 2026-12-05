import type { SelectedMode, TripModeToken } from '@/types/trip.types'

/** The modes a rider can pick on their own or in combination. */
export const PICKABLE_MODES = ['walking', 'biking', 'transit', 'driving'] as const
export type PickableMode = (typeof PICKABLE_MODES)[number]

/** Which modes are on: none means all of them. */
export type ModeSelection = PickableMode[]

const TOKENS: Record<PickableMode, TripModeToken[]> = {
  walking: [],
  biking: ['biking', 'bikeshare'],
  transit: ['transit'],
  driving: ['driving'],
}

/** The selection after tapping one mode: on if it was off, off if it was on. */
export function toggleMode(selection: ModeSelection, mode: PickableMode): ModeSelection {
  const next = selection.includes(mode) ? selection.filter(m => m !== mode) : [...selection, mode]
  return PICKABLE_MODES.filter(m => next.includes(m))
}

/** The planner's mode for a selection: one mode is planned as itself, several as every mode. */
export function plannedMode(selection: ModeSelection): SelectedMode {
  return selection.length === 1 ? selection[0] : 'multi'
}

/**
 * The modes left out of a plan: the rider's standing exclusions, except the
 * ones they picked this time, plus every mode they didn't pick.
 */
export function excludedFor(selection: ModeSelection, standing: readonly TripModeToken[]): TripModeToken[] {
  if (selection.length < 2) return [...standing]
  const picked = new Set(selection.flatMap(mode => TOKENS[mode]))
  const unpicked = PICKABLE_MODES.filter(mode => !selection.includes(mode)).flatMap(mode => TOKENS[mode])
  return [...new Set([...standing.filter(token => !picked.has(token)), ...unpicked])]
}

/** Whether a trip fits the selection. Walking to and from a ride always fits; walking the whole way needs walking picked. */
export function fitsSelection(selection: ModeSelection, segments: readonly { mode: string }[]): boolean {
  if (selection.length < 2 || selection.includes('walking')) return true
  return segments.some(segment => segment.mode !== 'walking')
}
