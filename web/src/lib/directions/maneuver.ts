import type { RouteInstruction } from '@/types/directions.types'

export type ManeuverKind =
  | 'straight'
  | 'slight-left'
  | 'slight-right'
  | 'left'
  | 'right'
  | 'sharp-left'
  | 'sharp-right'
  | 'keep-left'
  | 'keep-right'
  | 'uturn'
  | 'roundabout'
  | 'arrive'
  | 'board'

/** The type says what a maneuver is and the modifier which way; a keep is a slight `continue`. */
export function maneuverKind({ type, modifier }: Pick<RouteInstruction, 'type' | 'modifier'>): ManeuverKind {
  if (type === 'board') return 'board'
  if (type === 'destination') return 'arrive'
  if (type === 'roundabout') return 'roundabout'
  if (modifier === 'u-turn') return 'uturn'
  const side = modifier?.includes('left') ? 'left' : modifier?.includes('right') ? 'right' : null
  if (!side) return 'straight'
  if (type === 'continue' && modifier?.startsWith('slight')) return `keep-${side}`
  if (modifier?.startsWith('sharp')) return `sharp-${side}`
  if (modifier?.startsWith('slight')) return `slight-${side}`
  return side
}
