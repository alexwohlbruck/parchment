import type { InstructionModifier, InstructionType, RouteInstruction } from '../../../types/unified-routing.types'

/** A GraphHopper instruction `sign` as a maneuver: keeps are a slight `continue`, a reached via point a `destination`. */
const SIGN_MANEUVER: Record<number, { type: InstructionType; modifier?: InstructionModifier }> = {
  [-98]: { type: 'turn', modifier: 'u-turn' },
  [-8]: { type: 'turn', modifier: 'u-turn' },
  [-7]: { type: 'continue', modifier: 'slight-left' },
  [-6]: { type: 'roundabout' },
  [-3]: { type: 'turn', modifier: 'sharp-left' },
  [-2]: { type: 'turn', modifier: 'left' },
  [-1]: { type: 'turn', modifier: 'slight-left' },
  0: { type: 'continue', modifier: 'straight' },
  1: { type: 'turn', modifier: 'slight-right' },
  2: { type: 'turn', modifier: 'right' },
  3: { type: 'turn', modifier: 'sharp-right' },
  4: { type: 'destination' },
  5: { type: 'destination' },
  6: { type: 'roundabout' },
  7: { type: 'continue', modifier: 'slight-right' },
  8: { type: 'turn', modifier: 'u-turn' },
}

/** The maneuver a GraphHopper `sign` stands for; an unknown sign carries on. */
export function graphHopperManeuver(sign: number): Pick<RouteInstruction, 'type' | 'modifier'> {
  return SIGN_MANEUVER[sign] ?? { type: 'continue' }
}

/** A GraphHopper instruction's signposting: the motorway junction's number and where the signs point. */
export function graphHopperSigns(instruction: {
  motorway_junction?: string
  street_destination?: string
  street_destination_ref?: string
}): Pick<RouteInstruction, 'exitRef' | 'destination'> {
  const destination = [instruction.street_destination_ref, instruction.street_destination].filter(Boolean).join(' ')
  return {
    ...(instruction.motorway_junction && { exitRef: instruction.motorway_junction }),
    ...(destination && { destination }),
  }
}
